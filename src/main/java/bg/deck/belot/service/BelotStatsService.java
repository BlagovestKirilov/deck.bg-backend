package bg.deck.belot.service;

import bg.deck.belot.engine.TeamElo;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Team;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.model.BelotPlayerStats;
import bg.deck.belot.model.BelotSeat;
import bg.deck.belot.repository.BelotPlayerStatsRepository;
import bg.deck.common.constant.Constants;
import bg.deck.common.constant.RankingConstants;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.util.RankLadder;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What belot remembers about a player: the only place
 * {@link BelotPlayerStatsRepository} is spoken to.
 *
 * <p>A record is written when a game ends, for all four at once — belot is a
 * partnership game, and a win belongs to a pair rather than to whoever played
 * the last card. The rating moves the same way: see {@link TeamElo} for why
 * both partners take the same result.
 *
 * <p>A computer in one of the seats counts as
 * {@link RankingConstants#BOT_RATING} in its pair, as it does at santase and
 * табла, and keeps no record of its own.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class BelotStatsService {

    private final BelotPlayerStatsRepository belotPlayerStatsRepository;

    /** The record under this name, started on first sight. */
    @Transactional(readOnly = true)
    public BelotPlayerStats of(String username) {
        return belotPlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new BelotPlayerStats(username));
    }

    /** This player's belot record as every game's record is shown. Writes nothing. */
    @Transactional(readOnly = true)
    public GameStatsDTO view(String username) {
        BelotPlayerStats stats = of(username);
        return new GameStatsDTO(stats.getWins(), stats.getLosses(), stats.getRank().name(),
                RankLadder.placementGamesRemaining(stats.getGames()));
    }

    /**
     * Writes the result of a finished game against all four seats.
     *
     * <p>Called once, with the table that has just been won: a player who
     * leaves before the last card still played the game, and their record
     * says so. A seat whose account has since been deleted is skipped —
     * there is nobody left to hold the result.
     */
    @Transactional
    public void record(BelotGame game) {
        Team winner = game.getWinnerTeam();
        // A friendly table counts for nobody: no rating, no win, no loss.
        if (winner == null || game.isFriendly()) {
            return;
        }

        // Every rating is read before any is written: a pair is rated on what
        // the two of them brought to the table, not on what the first of them
        // has already been given for this same game.
        Map<Seat, BelotPlayerStats> before = recordsAt(game);

        double northSouth = ratingOf(game, before, Team.NORTH_SOUTH);
        double eastWest = ratingOf(game, before, Team.EAST_WEST);

        // A game given away — conceded, or left to run out — is lost by one
        // player, not by a pair: their partner did nothing wrong, so it goes on
        // the partner's record as a win. The table still tells them they lost.
        boolean forfeited = game.getForfeit() != null;

        for (BelotSeat seat : game.getSeats()) {
            BelotPlayerStats stats = before.get(seat.getSeat());
            if (stats == null) {
                continue;
            }
            boolean leaver = forfeited && seat.getUsername().equals(game.getForfeitedBy());
            boolean won = seat.team() == winner || (forfeited && !leaver);
            boolean sitsNorthSouth = seat.team() == Team.NORTH_SOUTH;

            int delta = TeamElo.delta(
                    sitsNorthSouth ? northSouth : eastWest,
                    sitsNorthSouth ? eastWest : northSouth,
                    won,
                    RankLadder.kFactor(stats.getGames()));
            // Whoever gave the game away lost it for two: their rating falls
            // twice as far. It is still one game and one loss on their record.
            if (leaver) {
                delta *= 2;
            }

            stats.record(won, delta);
            belotPlayerStatsRepository.save(stats);

            log.info("Belot: {} {} — rating {} ({}{}), rank {}", stats.getUsername(),
                    won ? "won" : "lost", stats.getRating(), delta >= 0 ? "+" : "", delta,
                    stats.getRank());
        }

        log.info("Belot: table {} is over, {} won", game.getId(), winner);
    }

    /**
     * A table someone never came to: everyone who did come is given the win,
     * their own pair rated against the other as any game is - a player whose
     * partner stayed away is not made to pay for it. Whoever did not come is
     * given nothing - no loss, no change. Nothing for a friendly table.
     */
    @Transactional
    public void recordNoShow(BelotGame game, Set<String> absent) {
        if (game.isFriendly()) {
            return;
        }
        Map<Seat, BelotPlayerStats> before = recordsAt(game);
        // Both pairs as they stood before anyone's win moved them.
        Map<Team, Double> pairs = new EnumMap<>(Team.class);
        for (Team team : Team.values()) {
            pairs.put(team, ratingOf(game, before, team));
        }

        for (BelotSeat seat : game.getSeats()) {
            BelotPlayerStats stats = before.get(seat.getSeat());
            if (stats == null || absent.contains(seat.getUsername())) {
                continue;
            }
            double ours = pairs.get(seat.team());
            double theirs = pairs.get(seat.team().opponent());
            int delta = TeamElo.delta(ours, theirs, true, RankLadder.kFactor(stats.getGames()));
            stats.record(true, delta);
            belotPlayerStatsRepository.save(stats);
            log.info("Belot: {} won table {} that {} did not come to - rating {} (+{})",
                    stats.getUsername(), game.getId(), absent, stats.getRating(), delta);
        }
    }

    /** The records of the people at the table: a computer has none, nor has a deleted account. */
    private Map<Seat, BelotPlayerStats> recordsAt(BelotGame game) {
        Map<Seat, BelotPlayerStats> records = new EnumMap<>(Seat.class);
        for (BelotSeat seat : game.getSeats()) {
            // A seat left by a deleted account carries a name nobody owns, and
            // two of them at one table would be one row written twice.
            if (seat.isBot() || Constants.DELETED_PLAYER.equals(seat.getUsername())) {
                continue;
            }
            records.put(seat.getSeat(), belotPlayerStatsRepository.findByUsername(seat.getUsername())
                    .orElseGet(() -> new BelotPlayerStats(seat.getUsername())));
        }
        return records;
    }

    /**
     * A pair as one number: the two of them, evenly, a computer at its fixed
     * rating. A deleted account is left out, so its partner stands for both.
     */
    private static double ratingOf(BelotGame game, Map<Seat, BelotPlayerStats> records, Team team) {
        List<Integer> pair = game.getSeats().stream()
                .filter(seat -> seat.team() == team && (seat.isBot() || records.containsKey(seat.getSeat())))
                .map(seat -> seat.isBot() ? RankingConstants.BOT_RATING : records.get(seat.getSeat()).getRating())
                .toList();

        if (pair.isEmpty()) {
            return BelotPlayerStats.STARTING_RATING;
        }

        return TeamElo.teamRating(pair.getFirst(), pair.getLast());
    }

    /** Forgets a player whose account is gone. */
    @Transactional
    public boolean forget(String username) {
        return belotPlayerStatsRepository.findByUsername(username)
                .map(stats -> {
                    belotPlayerStatsRepository.delete(stats);
                    return true;
                })
                .orElse(false);
    }
}
