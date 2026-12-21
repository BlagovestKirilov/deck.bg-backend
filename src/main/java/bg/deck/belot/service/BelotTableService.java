package bg.deck.belot.service;

import bg.deck.belot.bot.BelotBotConstants;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.BelotForfeit;
import bg.deck.belot.enums.Team;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.model.BelotMatchmaking;
import bg.deck.belot.model.BelotSeat;
import bg.deck.belot.repository.BelotGameRepository;
import bg.deck.common.constant.Constants;
import bg.deck.common.model.event.PlayingChanged;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.BadRequestException;
import java.util.Map;

/**
 * Tables: the only place {@link BelotGameRepository} is spoken to.
 *
 * <p>Belot needs four, so a table is made once and filled three times more.
 * Somebody looking for a game takes the oldest seat going, and when the fourth
 * sits down the table starts.
 *
 * <p>Seats are handed out in playing order — north, west, south, east — which
 * puts the first and third arrivals against the second and fourth. Nobody
 * chooses partners, and nobody waits for a foursome to assemble itself.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class BelotTableService {

    private final BelotGameRepository belotGameRepository;
    private final BelotMatchmakingService belotMatchmakingService;
    private final BelotSeedService belotSeedService;
    private final ApplicationEventPublisher events;

    /**
     * Sits this player down: back at their own table if they have one, at the
     * oldest table short of players otherwise, or at a new one.
     *
     * <p>One player at a time, enforced by the database. Everything below is
     * read-then-write — look for a table with room, open one if there is none
     * — and four people pressing Търси in the same second all read "no table
     * with room" and all open one. That is not a rare interleaving: it is what
     * happens every time a table fills up at once, and it put four players at
     * three tables the first time belot was played by four people.
     */
    @Transactional
    public BelotGame join(String username) {
        takeTheMatchmakingLock();

        Optional<BelotGame> existing = belotGameRepository.findUnfinishedGameOf(username);
        if (existing.isPresent()) {
            // Rejoining is simply finding them where they were.
            return existing.get();
        }

        BelotGame table = oldestTableWithRoom().orElseGet(this::openTable);
        Seat seat = table.freeSeats().getFirst();
        table.add(new BelotSeat(seat, username));

        if (table.isFull()) {
            table.setStatus(BelotGameStatus.PLAYING);
            // The dealer of the first hand is the last to sit down, so the
            // first to speak is the one who has been waiting longest.
            table.setDealerSeat(seat);
            // Four people came after all: a yes to computers is moot.
            table.getSeats().forEach(taken -> taken.setWantsComputers(false));
            log.info("Belot: table {} is full, {} deals first", table.getId(), seat);
            events.publishEvent(playersOf(table));
        }
        return belotGameRepository.save(table);
    }

    /**
     * Opens a private table for four friends, every seat taken: a friendly
     * game, which matchmaking never offers a seat at. Under the same lock as
     * {@link #join}, so none of the four can be sat down somewhere else in the
     * same moment; one who already is at a table refuses it for all four.
     */
    @Transactional
    public BelotGame openFriendly(Map<Seat, String> players) {
        takeTheMatchmakingLock();
        for (String username : players.values()) {
            if (belotGameRepository.findUnfinishedGameOf(username).isPresent()) {
                throw new BadRequestException(ExceptionConstants.TABLE_PLAYER_BUSY);
            }
        }
        BelotGame table = openTable();
        table.setFriendly(true);
        players.forEach((seat, username) -> table.add(new BelotSeat(seat, username)));
        table.setStatus(BelotGameStatus.PLAYING);
        // The one who gathered the table sits south and deals the first hand.
        table.setDealerSeat(Seat.SOUTH);
        BelotGame saved = belotGameRepository.save(table);
        log.info("Belot: friendly table {} for {}", saved.getId(), players);
        events.publishEvent(playersOf(saved));
        return saved;
    }

    /**
     * Opens a table for one player and three computers: practice, which moves
     * no rating and no record, and which matchmaking never offers a seat at.
     * The player sits south, their partner north. Under the matchmaking lock,
     * as every seating is; a player already at a table is found there instead.
     *
     * @param names the three names the computers sit under, for north, west and east
     */
    @Transactional
    public BelotGame openWithComputers(String username, List<String> names) {
        takeTheMatchmakingLock();
        Optional<BelotGame> existing = belotGameRepository.findUnfinishedGameOf(username);
        if (existing.isPresent() && existing.get().getStatus() != BelotGameStatus.WAITING) {
            return existing.get();
        }
        // Waiting somewhere for a fourth: they get up from it first.
        existing.ifPresent(waiting -> {
            waiting.getSeats().removeIf(seat -> seat.getUsername().equals(username));
            if (waiting.getSeats().isEmpty()) {
                belotGameRepository.delete(waiting);
            } else {
                belotGameRepository.save(waiting);
            }
        });

        BelotGame table = openTable();
        table.setFriendly(true);
        table.add(new BelotSeat(Seat.SOUTH, username));
        List<Seat> others = List.of(Seat.NORTH, Seat.WEST, Seat.EAST);
        for (int i = 0; i < others.size(); i++) {
            table.add(BelotSeat.computer(others.get(i), names.get(i)));
        }
        table.setStatus(BelotGameStatus.PLAYING);
        // The player deals the first hand, as whoever gathers a table does.
        table.setDealerSeat(Seat.SOUTH);
        BelotGame saved = belotGameRepository.save(table);
        log.info("Belot: practice table {} for {} and three computers", saved.getId(), username);
        events.publishEvent(playersOf(saved));
        return saved;
    }

    /**
     * This player says yes to computers in the free seats of the table they
     * wait at. Once every person at it has, the seats are filled and the
     * table starts; until then it waits, for the others' yes or for people.
     * A filled table counts for the rank of everyone at it
     * ({@link BelotStatsService#record}), so it is only for one that has
     * really waited - checked here, not taken from the screen - and nobody is
     * put at one without saying so.
     *
     * @param names names to sit the computers under, more than are needed
     * @return the table, started or still waiting, or empty when the player
     *         is not waiting at one
     */
    @Transactional
    public Optional<BelotGame> fillWithComputers(String username, List<String> names) {
        takeTheMatchmakingLock();
        Optional<BelotGame> seated = belotGameRepository.findUnfinishedGameOf(username);
        if (seated.isEmpty() || seated.get().getStatus() != BelotGameStatus.WAITING) {
            return Optional.empty();
        }
        BelotGame table = seated.get();
        if (!table.isOlderThan(BelotBotConstants.FILL_AFTER)) {
            throw new BadRequestException(BelotBotConstants.FILL_TOO_SOON);
        }
        table.seatOf(username).ifPresent(seat -> seat.setWantsComputers(true));
        if (!table.everyoneWantsComputers()) {
            log.info("Belot: {} wants computers at table {}, the others not yet", username, table.getId());
            return Optional.of(belotGameRepository.save(table));
        }
        return Optional.of(startWithComputers(table, names, username));
    }

    /** Every free seat to a computer, and the table starts, ranked as one of people is. */
    private BelotGame startWithComputers(BelotGame table, List<String> names, String by) {
        List<String> free = new ArrayList<>(names);
        Seat last = null;
        for (Seat seat : table.freeSeats()) {
            table.add(BelotSeat.computer(seat, free.removeFirst()));
            last = seat;
        }
        table.setStatus(BelotGameStatus.PLAYING);
        // As when a table fills with people: the last to sit down deals.
        table.setDealerSeat(last != null ? last : Seat.SOUTH);
        BelotGame saved = belotGameRepository.save(table);
        log.info("Belot: table {} filled with computers, everyone at it agreed (after {})", saved.getId(), by);
        events.publishEvent(playersOf(saved));
        return saved;
    }

    /** The table this player is at, if any. */
    @Transactional(readOnly = true)
    public Optional<BelotGame> tableOf(String username) {
        return belotGameRepository.findUnfinishedGameOf(username);
    }

    /** The finished tables this player sat at, newest first. */
    @Transactional(readOnly = true)
    public List<BelotGame> finishedTablesOf(String username, int limit) {
        return belotGameRepository.findFinishedGamesOf(username, PageRequest.of(0, limit));
    }

    @Transactional(readOnly = true)
    public Optional<BelotGame> find(UUID id) {
        return belotGameRepository.findById(id);
    }

    @Transactional
    public BelotGame save(BelotGame game) {
        return belotGameRepository.save(game);
    }

    /**
     * Gets this player up from a table that is still waiting for its fourth.
     *
     * <p>Only a table that has not started: once the cards are out, leaving is
     * a surrender and goes through {@link #concede}. A table left with nobody
     * at it is not kept — it would only be found again as the oldest table
     * with room, by somebody who would then wait at it alone.
     *
     * <p>Whoever is left may all have said yes to computers already - the
     * one who got up was the yes still missing - and then the table is filled
     * and starts, as if the last of them had just said it.
     *
     * @param names names for the computers, should the table be filled
     * @return the table they got up from, while somebody is still sitting at
     *         it, so the others can be told there is a free seat again - or
     *         that it has started
     */
    @Transactional
    public Optional<BelotGame> leaveWaiting(String username, List<String> names) {
        // Asked on every closed socket, most of them nobody's at a waiting
        // table: the lock is only taken for one who is, and the table read
        // again under it, since the fourth may have sat down in between.
        if (!isWaiting(username)) {
            return Optional.empty();
        }
        takeTheMatchmakingLock();
        Optional<BelotGame> seated = belotGameRepository.findUnfinishedGameOf(username);
        if (seated.isEmpty() || seated.get().getStatus() != BelotGameStatus.WAITING) {
            return Optional.empty();
        }

        BelotGame table = seated.get();
        table.getSeats().removeIf(seat -> seat.getUsername().equals(username));
        log.info("Belot: {} got up from table {} before it started, {} still seated",
                username, table.getId(), table.getSeats().size());

        if (table.getSeats().isEmpty()) {
            belotGameRepository.delete(table);
            return Optional.empty();
        }
        if (table.everyoneWantsComputers()) {
            return Optional.of(startWithComputers(table, names, username));
        }
        return Optional.of(belotGameRepository.save(table));
    }

    private boolean isWaiting(String username) {
        return belotGameRepository.findUnfinishedGameOf(username)
                .filter(game -> game.getStatus() == BelotGameStatus.WAITING)
                .isPresent();
    }

    private Optional<BelotGame> oldestTableWithRoom() {
        List<BelotGame> waiting = belotGameRepository.findByStatusOrderByCreatedAtAsc(BelotGameStatus.WAITING);
        return waiting.stream().filter(game -> !game.isFull()).findFirst();
    }

    /**
     * Blocks until whoever else is being seated has been.
     *
     * <p>Released when this transaction commits, so the next player in reads
     * a table that already has the last one sitting at it. See
     * {@link BelotMatchmaking} for why the lock is a row of its own, and
     * {@link BelotMatchmakingService} for why creating that row needs a
     * transaction of its own.
     */
    private void takeTheMatchmakingLock() {
        if (belotMatchmakingService.lock()) {
            return;
        }

        // Only on a database the changeset has not reached, which in practice
        // means a test. Created in a transaction of its own, so the players
        // who lose the race to create it still have a working transaction to
        // be seated in — this one, which was suspended while that happened.
        try {
            belotMatchmakingService.ensureRowExists();
        } catch (DataIntegrityViolationException raced) {
            log.debug("Belot: another thread created the matchmaking lock row first");
        }

        belotMatchmakingService.lock();
    }

    private BelotGame openTable() {
        BelotGame table = new BelotGame();
        byte[] seed = belotSeedService.newSeed();
        table.setServerSeed(seed);
        // Committed before anyone sits down, let alone before a card is dealt.
        table.setServerSeedHash(belotSeedService.hash(seed));
        return table;
    }

    /**
     * One player gives up, and the game goes to the other pair.
     *
     * <p>A concession binds the partner. There is no way for it not to: belot
     * is scored per pair, the sheet has two columns, and a game cannot end for
     * two of the four and go on for the other two. So the client says out loud
     * whose game is being given up before it asks for this.
     *
     * <p>The score stands as it was. A conceded game is not a 151, and nothing
     * is invented to make it look like one — what is recorded is who won.
     */
    @Transactional
    public void concede(BelotGame game, BelotSeat seat, BelotForfeit how) {
        game.setWinnerTeam(seat.team().opponent());
        game.setStatus(BelotGameStatus.FINISHED);
        game.setForfeit(how);
        game.setForfeitedBy(seat.getUsername());
        belotGameRepository.save(game);
        events.publishEvent(playersOf(game));

        log.info("Belot: {} {} table {}, so it goes to {} ({}-{})",
                seat.getUsername(), how == BelotForfeit.INACTIVITY ? "ran out of time three times at" : "conceded",
                game.getId(), game.getWinnerTeam(), game.getNorthSouthScore(), game.getEastWestScore());
    }

    /**
     * The table ends before it began: someone did not come. {@code winner}
     * is the pair that was all there, or null when both pairs were short -
     * then nobody won.
     */
    @Transactional
    public void noShow(BelotGame game, Team winner, String absent) {
        game.setWinnerTeam(winner);
        game.setStatus(BelotGameStatus.FINISHED);
        game.setForfeit(BelotForfeit.NO_SHOW);
        game.setForfeitedBy(absent);
        belotGameRepository.save(game);
        events.publishEvent(playersOf(game));

        log.info("Belot: {} did not come to table {}, so it goes to {}", absent, game.getId(), winner);
    }

    /**
     * One more turn the table had to take for this seat.
     *
     * @return how many that makes, over the whole game
     */
    @Transactional
    public int missedTurn(BelotGame game, Seat seat) {
        BelotSeat missed = game.getSeats().stream()
                .filter(taken -> taken.getSeat() == seat)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + seat + " at table " + game.getId()));
        int missedTurns = missed.missTurn();
        belotGameRepository.save(game);
        log.info("Belot: {} at table {} has now missed {} turn(s)", missed.getUsername(), game.getId(), missedTurns);
        return missedTurns;
    }

    /**
     * Renames every seat a deleted account sat in.
     *
     * <p>The seats stay. A finished game still has to say four people were
     * at it, and a game their partner played should not lose its record
     * because the opponent closed their account. What goes is the name.
     *
     * @return how many seats were renamed
     */
    @Transactional
    public int anonymise(String username) {
        List<BelotGame> games = belotGameRepository.findGamesOf(username);

        int renamed = 0;
        for (BelotGame game : games) {
            for (BelotSeat seat : game.getSeats()) {
                if (seat.getUsername().equals(username)) {
                    seat.setUsername(Constants.DELETED_PLAYER);
                    renamed++;
                }
            }
            // A game they forfeited names them a second time.
            if (username.equals(game.getForfeitedBy())) {
                game.setForfeitedBy(Constants.DELETED_PLAYER);
            }
            belotGameRepository.save(game);
        }
        return renamed;
    }

    /** All four, for their friends to hear they sat down or got up. */
    static PlayingChanged playersOf(BelotGame table) {
        return new PlayingChanged(table.getSeats().stream().map(BelotSeat::getUsername).toList());
    }

    /** Players waiting for a table to fill — for the dashboard. */
    @Transactional(readOnly = true)
    public long countSearching() {
        return belotGameRepository.countSeatsByStatus(BelotGameStatus.WAITING);
    }

    /** Tables being played now — for the dashboard. */
    @Transactional(readOnly = true)
    public long countInProgress() {
        return belotGameRepository.countByStatus(BelotGameStatus.PLAYING);
    }

    /** Games dealt at tables opened since then, friendly or ranked — for the dashboard. */
    @Transactional(readOnly = true)
    public long countStartedSince(Instant since, boolean friendly) {
        return belotGameRepository.countByCreatedAtGreaterThanEqualAndStatusNotAndFriendly(
                since, BelotGameStatus.WAITING, friendly);
    }

    /** Games finished since then — for the dashboard. */
    @Transactional(readOnly = true)
    public long countFinishedSince(Instant since) {
        return belotGameRepository.countByStatusAndUpdatedAtGreaterThanEqual(BelotGameStatus.FINISHED, since);
    }
}
