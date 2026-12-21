package bg.deck.belot.service;

import bg.deck.belot.model.event.BelotNoShow;
import bg.deck.belot.model.event.BelotTableReady;
import bg.deck.common.scheduler.StartGate;
import bg.deck.common.enums.Reaction;
import bg.deck.common.service.ReactionService;
import bg.deck.belot.bot.BelotBotConstants;
import bg.deck.belot.bot.BelotBotStandIn;
import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Bidding;
import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.DealScorer;
import bg.deck.belot.engine.Dealing;
import bg.deck.belot.engine.Declaration;
import bg.deck.belot.engine.Declarations;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Team;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.model.BelotDeal;
import bg.deck.belot.enums.BelotDealStatus;
import bg.deck.belot.enums.DealResult;
import bg.deck.belot.enums.BelotForfeit;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.model.BelotPlay;
import bg.deck.belot.model.BelotSeat;
import bg.deck.belot.model.event.BelotTurnClock;
import bg.deck.belot.model.request.BelotBidRequest;
import bg.deck.belot.model.request.BelotCutRequest;
import bg.deck.belot.model.request.BelotPlayRequest;
import bg.deck.belot.model.response.BelotAnnouncement;
import bg.deck.belot.model.response.BelotBidView;
import bg.deck.belot.model.response.BelotBiddingView;
import bg.deck.belot.model.response.BelotDealRow;
import bg.deck.belot.model.response.BelotDeclarationView;
import bg.deck.belot.model.response.BelotDeclarationsView;
import bg.deck.belot.model.response.BelotPlayView;
import bg.deck.belot.model.response.BelotPlayedCard;
import bg.deck.belot.model.response.BelotSeatView;
import bg.deck.belot.model.response.BelotStateResponse;
import bg.deck.belot.model.response.BelotTrickView;
import bg.deck.belot.model.response.BelotTurnView;
import bg.deck.common.exception.IllegalMoveException;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.WebSocketService;

import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * What a player asks of belot: sit down, look at the table, say something.
 *
 * <p>Holds no repository of its own. The table is {@link BelotTableService}'s,
 * the deal is {@link BelotDealService}'s, and this arranges them in the order a
 * turn happens: change something, then tell all four what the table looks like
 * from where they are sitting.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class BelotService {

    /** The catalogue code: in the availability table and the search topic. */
    public static final String BELOT = "BELOT";

    /**
     * How many times a player's time may run out in one game. At the third
     * their pair gives the game up, as at the santase and tabla tables — and
     * a table nobody is playing at any more ends, rather than playing itself
     * for ever.
     */
    public static final int MISSED_TURNS_TO_FORFEIT = 3;

    private final BelotTableService belotTableService;
    private final BelotDealService belotDealService;
    private final BelotPlayService belotPlayService;
    private final BelotTurnService belotTurnService;
    private final BelotPlayerService belotPlayerService;
    private final BelotStatsService belotStatsService;
    private final AvailabilityService availabilityService;
    private final ReactionService reactionService;
    private final WebSocketService webSocketService;
    private final StartGate startGate;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Sits a player down, and deals if that filled the table.
     *
     * <p>Gated like the other two searches: nobody joins a queue for a game
     * they are not being offered.
     */
    @Transactional
    public void search(String username) {
        availabilityService.requireAvailable(BELOT, username);
        belotPlayerService.ensureKnown(username);

        BelotGame table = belotTableService.join(username);
        if (table.isFull() && belotDealService.current(table).isEmpty()) {
            dealNext(table, Duration.ZERO);
            holdStart(table);
        }

        tellEveryone(table);
    }

    /**
     * Seats four friends at a private table of their own and deals: a friendly
     * game, which moves no rating and no record. Asked by a table invitation
     * once all four have said yes.
     *
     * @return the new table's id
     */
    @Transactional
    public UUID startFriendly(Map<Seat, String> players) {
        players.values().forEach(username -> {
            availabilityService.requireAvailable(BELOT, username);
            belotPlayerService.ensureKnown(username);
        });
        BelotGame table = belotTableService.openFriendly(players);
        dealNext(table, Duration.ZERO);
        holdStart(table);
        tellEveryone(table);
        return table.getId();
    }

    /**
     * A table with the computer at it: practice - this player and three
     * computers - or, with {@code fill}, this player's yes to computers in
     * the free seats of the table they are waiting at, which is filled once
     * everyone at it has said yes. Practice counts for nobody; a filled table
     * counts for the rank of the people at it. The table is told as any is,
     * and the state is the answer to the search.
     *
     * @param names names for the computers, more than three, already shuffled
     */
    @Transactional
    public void searchWithComputers(String username, boolean fill, List<String> names) {
        availabilityService.requireAvailable(BELOT, username);
        belotPlayerService.ensureKnown(username);

        BelotGame table = fill
                ? belotTableService.fillWithComputers(username, names)
                        .orElseThrow(() -> new IllegalMoveException(username + " is not waiting at a table to fill"))
                : belotTableService.openWithComputers(username, names);
        dealIfStarted(table);
        tellEveryone(table);
    }

    /** The first hand, for a table that has just started; nothing for one still waiting. */
    private void dealIfStarted(BelotGame table) {
        if (table.getStatus() == BelotGameStatus.PLAYING && belotDealService.current(table).isEmpty()) {
            dealNext(table, Duration.ZERO);
            holdStart(table);
        }
    }

    /**
     * This player's own view again — a reload, or a reconnect.
     *
     * <p>Returned, so the screen can draw the table from the answer before its
     * socket is up, and sent on the socket as well, for a client from before
     * the answer carried it.
     *
     * @return their view, or nothing when they are at no table and the screen
     *         offers them the way to find one
     */
    @Transactional(readOnly = true)
    public Optional<BelotStateResponse> sendState(String username) {
        return belotTableService.tableOf(username).map(table -> {
            BelotStateResponse view = viewFor(table, username);
            webSocketService.notifyBelotUpdate(username, view);
            return view;
        });
    }

    /**
     * One turn of the bidding, from whoever is calling.
     *
     * <p>The seat comes from the table, never from the request: a request that
     * could name a seat could name somebody else's.
     */
    @Transactional
    public void bid(String username, BelotBidRequest request) {
        BelotGame table = tableFor(username);
        BelotSeat seat = seatFor(table, username);
        BelotDeal deal = belotDealService.current(table).orElseThrow(
                () -> new IllegalMoveException("No deal in progress at table " + table.getId()));
        bidFor(table, deal, new BidAction(seat.getSeat(), request.kind(), request.contract()));
    }

    /**
     * A seat's turn of the bidding. The player's own request comes here; so
     * does the computer, which plays a seat by its table rather than by a
     * signed-in name.
     */
    @Transactional
    public void bidFor(BelotGame table, BelotDeal deal, BidAction action) {
        if (deal.isAwaitingCut()) {
            throw new IllegalMoveException("The deck has not been cut yet at table " + table.getId());
        }

        try {
            belotDealService.bid(deal, action);
        } catch (IllegalArgumentException e) {
            // The engine refuses a call that is not legal now. From the
            // player's side that is a call that arrived too late, or a client
            // offering a button it should not have.
            throw new IllegalMoveException(e.getMessage(), e);
        }
        belotDealService.passWhereThereIsNoChoice(deal);

        // Nobody wanted it: the next seat deals, and the table is told once.
        if (deal.getStatus() == BelotDealStatus.THROWN_IN) {
            dealNext(table, Duration.ZERO);
        }

        tellEveryone(table);
    }

    /**
     * The player on the dealer's left cuts the deck.
     *
     * <p>Only the picture of a cut — the hand was dealt from the seed before
     * it, so where the deck is cut changes no card. It is kept on the deal so
     * that every screen shows the same cut at the same moment, and the bidding
     * waits for it.
     */
    @Transactional
    public void cut(String username, BelotCutRequest request) {
        BelotGame table = tableFor(username);
        BelotSeat seat = seatFor(table, username);
        BelotDeal deal = belotDealService.current(table).orElseThrow(
                () -> new IllegalMoveException("No deal in progress at table " + table.getId()));
        cutFor(table, deal, seat.getSeat(), request.at());
    }

    /** A seat cuts the deck: the player's request, or the computer's. */
    @Transactional
    public void cutFor(BelotGame table, BelotDeal deal, Seat seat, int at) {
        if (startGate.isHeld(table.getId())) {
            throw new IllegalMoveException("Table " + table.getId() + " has not started yet");
        }
        if (!deal.isAwaitingCut()) {
            throw new IllegalMoveException("Nothing to cut at table " + table.getId());
        }
        if (deal.cutter() != seat) {
            throw new IllegalMoveException(seat + " does not cut at table " + table.getId());
        }

        belotDealService.cut(deal, at, Instant.now().plus(belotTurnService.dealPause()));
        tellEveryone(table);
    }

    /**
     * Deals the next hand and holds it for the cut, whose clock starts once
     * {@code pause} is over — the count of the hand before, if there was one.
     */
    /**
     * A new table waits for the people at it - the computers are not waited
     * for - and starts once they are all there. One who has not come by
     * then ends it before it begins: {@link #finishByNoShow}.
     */
    private void holdStart(BelotGame table) {
        UUID tableId = table.getId();
        List<String> people = table.getSeats().stream()
                .filter(seat -> !seat.isBot())
                .map(BelotSeat::getUsername)
                .toList();
        startGate.hold(tableId, people,
                () -> eventPublisher.publishEvent(new BelotTableReady(tableId)),
                absent -> eventPublisher.publishEvent(new BelotNoShow(tableId, absent)));
    }

    /**
     * This player's screen is connected and has shown who sits where: the
     * table starts once everyone at it has said so.
     */
    public void ready(String username) {
        belotTableService.tableOf(username)
                .ifPresent(table -> startGate.ready(table.getId(), username));
    }

    /**
     * Everyone is at the new table: the first cut's clock starts now, and
     * all four are told the game is under way. Called from another bean, for
     * its transaction - {@link BelotTurnTimer} does.
     */
    @Transactional
    public void start(UUID tableId) {
        belotTableService.find(tableId).ifPresent(table -> {
            belotDealService.current(table)
                    .filter(BelotDeal::isAwaitingCut)
                    .ifPresent(deal -> belotDealService.awaitCut(deal, Instant.now()));
            tellEveryone(table);
        });
    }

    private void dealNext(BelotGame table, Duration pause) {
        BelotDeal next = belotDealService.dealNext(table);
        belotDealService.awaitCut(next, Instant.now().plus(pause));
    }

    /**
     * One card, from whoever is calling.
     *
     * <p>As with a bid, the seat comes from the table rather than the
     * request. When the card was the last of the deal the score sheet is
     * written and, unless that finished the game, the next hand is dealt —
     * so the four of them are told once, about a table that has already
     * moved on.
     */
    @Transactional
    public void play(String username, BelotPlayRequest request) {
        BelotGame table = tableFor(username);
        BelotSeat seat = seatFor(table, username);
        BelotDeal deal = belotDealService.current(table).orElseThrow(
                () -> new IllegalMoveException("No deal in progress at table " + table.getId()));
        playFor(table, deal, seat.getSeat(), request.card(), request.announce(), request.belote());
    }

    /** A seat plays a card, with what it says as it does: the player's request, or the computer's. */
    @Transactional
    public void playFor(BelotGame table, BelotDeal deal, Seat seat, Card card, String announce, Boolean belote) {
        if (belotTurnService.isTakingTrick(deal, Instant.now())) {
            throw new IllegalMoveException("The last trick is still being taken at table " + table.getId());
        }

        try {
            belotPlayService.play(table, deal, seat, card, announce, belote);
        } catch (IllegalArgumentException e) {
            throw new IllegalMoveException(e.getMessage(), e);
        }

        if (deal.getStatus() == BelotDealStatus.FINISHED
                && table.getStatus() != BelotGameStatus.FINISHED) {
            dealNext(table, belotTurnService.handPause());
        }

        tellEveryone(table);
    }

    /**
     * Gets up from a table still short of four — back to the games, or the
     * page closed. The others at it are told a seat is free again. A table
     * already being played is not left this way: that is {@link #surrender}.
     * If everyone left at it had said yes to computers, it starts with them.
     */
    @Transactional
    public void leave(String username) {
        belotTableService.leaveWaiting(username, BelotBotConstants.shuffledNames()).ifPresent(table -> {
            dealIfStarted(table);
            tellEveryone(table);
        });
    }

    /**
     * A player gives up, and the game goes to the other pair.
     *
     * <p>It costs whoever gave up twice the rating and gives their partner the
     * win ({@link BelotStatsService#record}), which is what the client says
     * before it asks.
     *
     * <p>Idempotent on purpose. A table that is already over — because their
     * partner pressed it a moment earlier, or because the last card fell — is
     * left alone rather than refused.
     */
    @Transactional
    /**
     * A reaction to the table: all four see it. Nothing happens for a player
     * at no table, or at one that has finished.
     */
    public void react(String username, Reaction reaction) {
        belotTableService.tableOf(username)
                .filter(table -> table.getStatus() != BelotGameStatus.FINISHED)
                .ifPresent(table -> reactionService.send(username,
                        table.getSeats().stream().map(BelotSeat::getUsername).toList(), reaction));
    }

    public void surrender(String username) {
        Optional<BelotGame> seated = belotTableService.tableOf(username);
        if (seated.isEmpty() || seated.get().getStatus() == BelotGameStatus.FINISHED) {
            // Nothing to give up. Their partner pressed it a moment ago, or
            // the last card has just been played. Neither is an error, and a
            // 500 for the slower of two hands is worse than doing nothing.
            return;
        }

        BelotGame table = seated.get();
        BelotSeat seat = seatFor(table, username);
        forfeit(table, seat, BelotForfeit.SURRENDER);
    }

    /**
     * Someone did not come to a new table in time: it ends before its first
     * cut. Everyone who came is given the win, a player whose partner stayed
     * away too, and whoever did not come is given nothing
     * ({@link BelotStatsService#recordNoShow}). The table's winner is the
     * pair that was all there, or none when both pairs were short.
     */
    @Transactional
    public void finishByNoShow(UUID tableId, Set<String> absent) {
        belotTableService.find(tableId)
                .filter(table -> table.getStatus() != BelotGameStatus.FINISHED)
                .ifPresent(table -> {
                    belotDealService.current(table)
                            .filter(deal -> deal.getStatus() == BelotDealStatus.BIDDING
                                    || deal.getStatus() == BelotDealStatus.PLAYING)
                            .ifPresent(belotDealService::abandon);
                    List<BelotSeat> missing = table.getSeats().stream()
                            .filter(seat -> !seat.isBot() && absent.contains(seat.getUsername()))
                            .toList();
                    Set<Team> shortPairs = missing.stream().map(BelotSeat::team).collect(Collectors.toSet());
                    Team winner = shortPairs.size() == 1 ? shortPairs.iterator().next().opponent() : null;
                    belotTableService.noShow(table, winner,
                            missing.isEmpty() ? null : missing.getFirst().getUsername());
                    belotStatsService.recordNoShow(table, absent);
                    tellEveryone(table);
                });
    }

    /**
     * The game goes to the other pair: the hand in progress is given up on,
     * the result is written for all four, and the table is told.
     */
    private void forfeit(BelotGame table, BelotSeat seat, BelotForfeit how) {
        belotDealService.current(table)
                .filter(deal -> deal.getStatus() == BelotDealStatus.BIDDING
                        || deal.getStatus() == BelotDealStatus.PLAYING)
                .ifPresent(belotDealService::abandon);
        belotTableService.concede(table, seat, how);
        belotStatsService.record(table);

        tellEveryone(table);
    }

    /**
     * The table this player is at.
     *
     * <p>Not being at one is the player's situation, not a fault: the game
     * finished while their tap was in flight, or they have two tabs open. So
     * it is a refused move rather than a 500.
     */
    private BelotGame tableFor(String username) {
        return belotTableService.tableOf(username).orElseThrow(
                () -> new IllegalMoveException(username + " is not at a belot table"));
    }

    private BelotSeat seatAt(BelotGame table, Seat seat) {
        return table.getSeats().stream()
                .filter(taken -> taken.getSeat() == seat)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No " + seat + " at table " + table.getId()));
    }

    private BelotSeat seatFor(BelotGame table, String username) {
        return table.seatOf(username).orElseThrow(
                () -> new IllegalStateException(username + " has no seat at table " + table.getId()));
    }

    /** The clock of every table with a turn on, for setting the timers again after a restart. */
    @Transactional(readOnly = true)
    public List<BelotTurnClock> liveClocks() {
        return belotDealService.inProgress().stream()
                .map(this::clockFor)
                .filter(BelotTurnClock::isRunning)
                .toList();
    }

    /** Where this deal's clock stands now, read fresh — empty when nobody is to act. */
    @Transactional(readOnly = true)
    public Optional<BelotTurnClock> clockOf(UUID dealId) {
        return belotDealService.byId(dealId)
                .map(this::clockFor)
                .filter(BelotTurnClock::isRunning);
    }

    /**
     * Acts for the seat at this deal whose time is up, and tells its table.
     *
     * <p>Must be called from another bean — {@link BelotTurnTimer} does. Its
     * transaction is what loads the bids and the plays, and a caller inside
     * this class gets no transaction at all: every table with an absent
     * player threw on the first lazy collection, and the table sat there for
     * ever. Which is what a player saw: a clock reaching zero and nothing
     * happening.
     *
     * @return whether there was anything to do
     */
    @Transactional
    public boolean actFor(UUID dealId) {
        // Read in this transaction: a detached deal cannot load the bids or
        // the plays that deciding anything needs.
        return belotDealService.byId(dealId).map(this::actOn).orElse(false);
    }

    /**
     * A screen at this player's table says the clock has reached nought.
     *
     * <p>{@link BelotTurnTimer} gets there too, a moment after the deadline.
     * The screens are kept as well: whichever arrives first is acted on,
     * so a table never waits on one of them alone. The rest find the
     * turn already taken and do nothing — and should two arrive together,
     * the second is refused by the unique place every bid and card has.
     *
     * <p>Nothing is taken on the screen's word: the deadline is the server's,
     * and a turn that has not run out is left alone.
     */
    @Transactional
    public void timeUp(String username) {
        belotTableService.tableOf(username)
                .flatMap(belotDealService::current)
                .ifPresent(this::actOn);
    }

    private boolean actOn(BelotDeal deal) {
        BelotGame table = deal.getGame();
        // No clock runs while the table waits for its players: nobody is late.
        if (startGate.isHeld(table.getId())) {
            return false;
        }
        // Read before acting: acting moves the turn on.
        Optional<Seat> absent = belotTurnService.toAct(deal);
        boolean cutting = deal.isAwaitingCut();
        // The card is the computer's choice from that seat, not the first
        // legal one: a partner should not lose a trick to a slow turn.
        if (!belotTurnService.actForAbsentPlayer(table, deal, (seat, legal) -> BelotBotStandIn.cardFor(
                deal, seat, belotPlayService.handOf(table, deal, seat), legal, declarationsSaid(table, deal)))) {
            return false;
        }

        // A missed cut is not counted. The deck is cut for them and no card
        // changes, so it is not a turn the table lost; a bid or a card is.
        // Nor is a turn that ended the game: there is nothing left to give up.
        if (absent.isPresent() && !cutting && table.getStatus() != BelotGameStatus.FINISHED
                && belotTableService.missedTurn(table, absent.get()) >= MISSED_TURNS_TO_FORFEIT) {
            forfeit(table, seatAt(table, absent.get()), BelotForfeit.INACTIVITY);
            return true;
        }

        belotDealService.passWhereThereIsNoChoice(deal);

        // A thrown-in or finished hand is followed by the next one, exactly
        // as it is when a player does the acting.
        if (deal.getStatus() == BelotDealStatus.THROWN_IN) {
            dealNext(table, Duration.ZERO);
        } else if (deal.getStatus() == BelotDealStatus.FINISHED
                && table.getStatus() != BelotGameStatus.FINISHED) {
            dealNext(table, belotTurnService.handPause());
        }

        tellEveryone(table);
        return true;
    }

    /**
     * Tells all four what happened, and sets the turn clock to match.
     *
     * <p>Every change to a table ends here, so this is the one place the
     * clock is published from: whatever moved the table, its timer follows.
     */
    private void tellEveryone(BelotGame table) {
        // A computer has no screen: it hears of the turn by the clock below.
        table.getSeats().stream().filter(seat -> !seat.isBot())
                .forEach(seat -> tell(table, seat.getUsername()));
        // Held at the start: no clock, so no timer and no computer moves.
        if (startGate.isHeld(table.getId())) {
            eventPublisher.publishEvent(new BelotTurnClock(table.getId(), null, null));
            return;
        }
        eventPublisher.publishEvent(belotDealService.current(table)
                .map(this::clockFor)
                .orElseGet(() -> new BelotTurnClock(table.getId(), null, null)));
    }

    private BelotTurnClock clockFor(BelotDeal deal) {
        return new BelotTurnClock(deal.getGame().getId(), deal.getId(),
                belotTurnService.deadline(deal).orElse(null));
    }

    private void tell(BelotGame table, String username) {
        webSocketService.notifyBelotUpdate(username, viewFor(table, username));
    }

    /** The table as one seat sees it, with that seat's hand and nobody else's. */
    private BelotStateResponse viewFor(BelotGame table, String username) {
        Seat seat = table.seatOf(username).map(BelotSeat::getSeat).orElse(null);
        Optional<BelotDeal> deal = belotDealService.current(table);
        List<BelotDeal> history = belotDealService.history(table);

        List<Card> hand = List.of();
        if (deal.isPresent() && seat != null) {
            // Nothing until the deck is cut, five while the bidding is on, then
            // what is left of the eight — and nothing once the hand is over.
            // The deck is cut before it is dealt: sending the five while the
            // cut was awaited showed a player their next hand early wherever
            // the screen did not hide it (reduced motion, or the last hand's
            // result still up when the new deal arrived). A finished deal
            // still has the eight it was dealt, and sending those back put a
            // full hand in front of a player whose game had just ended.
            hand = switch (deal.get().getStatus()) {
                case BIDDING -> deal.get().isAwaitingCut()
                        ? List.of()
                        : belotDealService.visibleHand(table, deal.get(), seat);
                case PLAYING -> belotPlayService.handOf(table, deal.get(), seat);
                case THROWN_IN, FINISHED, ABANDONED -> List.of();
            };
        }

        return new BelotStateResponse(
                table.getId(),
                table.getStatus(),
                table.getWinnerTeam(),
                table.getForfeit(),
                table.getForfeitedBy(),
                table.getServerSeedHash(),
                table.getSeats().stream()
                        .map(taken -> new BelotSeatView(taken.getSeat(), taken.team(),
                                taken.getUsername(), cardsLeft(deal, taken.getSeat()), taken.getMissedTurns(),
                                taken.isBot(), taken.isWantsComputers()))
                        .toList(),
                seat,
                deal.map(BelotDeal::getDealNumber).orElse(null),
                deal.map(BelotDeal::getDealerSeat).orElse(null),
                deal.map(BelotDeal::getStatus).orElse(null),
                hand,
                deal.map(current -> biddingFor(current, seat)).orElse(null),
                deal.map(current -> playFor(table, current, seat)).orElse(null),
                deal.map(this::turnFor).orElse(null),
                deal.map(current -> declarationsFor(table, current)).orElse(null),
                sheetOf(table, history),
                lastTrickOf(history),
                deal.isPresent() ? deal.get().getCutAt() : Integer.valueOf(0),
                table.getNorthSouthScore(),
                table.getEastWestScore(),
                table.getHangingPoints(),
                table.isFriendly(),
                startGate.isHeld(table.getId()),
                noShowAt(table));
    }

    /** Who did not come to this table, or null when everyone did. */
    private List<String> noShowAt(BelotGame table) {
        Set<String> absent = startGate.absentFrom(table.getId());
        return absent.isEmpty() ? null : List.copyOf(absent);
    }

    /**
     * How many cards a seat is still holding — public, as it is at a table.
     *
     * <p>Five during the bidding, because that is all that has been dealt.
     */
    private int cardsLeft(java.util.Optional<BelotDeal> deal, Seat seat) {
        return deal.map(current -> switch (current.getStatus()) {
            // Nobody holds a card before the deck is cut and dealt.
            case BIDDING -> current.isAwaitingCut() ? 0 : Dealing.BEFORE_BIDDING;
            case PLAYING -> Dealing.HAND_SIZE - current.playedBy(seat).size();
            // A hand that is over, however it ended: nobody is holding
            // anything at the table any more.
            case THROWN_IN, FINISHED, ABANDONED -> 0;
        }).orElse(0);
    }

    /**
     * The bidding, with the calls this seat may make now and no others.
     *
     * <p>Sending every seat its own legal moves rather than the rules is what
     * keeps the client from having to know them — and from offering a button
     * the server would refuse.
     */
    private BelotBiddingView biddingFor(BelotDeal deal, Seat seat) {
        if (deal.getStatus() != BelotDealStatus.BIDDING) {
            return null;
        }
        Bidding bidding = deal.bidding();

        // No call is open to anybody until the deck is cut: a bid then is
        // refused, so offering one put live-looking buttons in front of the
        // first bidder wherever the screen did not cover them with the cut.
        List<BelotBidView> yours = bidding.toAct() == seat && !deal.isAwaitingCut()
                ? bidding.legalActions().stream().map(BelotBidView::of).toList()
                : List.of();

        return new BelotBiddingView(
                bidding.toAct(),
                bidding.highestBid(),
                bidding.bidder(),
                bidding.doubling(),
                deal.getBids().stream().map(bid -> BelotBidView.of(bid.action())).toList(),
                yours);
    }

    /**
     * The trick on the table, and what this seat may add to it.
     *
     * <p>{@code yours} is empty unless it is their turn, so the client has
     * no rule to apply and no card to offer that would be refused.
     */
    private BelotPlayView playFor(BelotGame table, BelotDeal deal, Seat seat) {
        if (deal.getStatus() != BelotDealStatus.PLAYING) {
            return null;
        }
        Trick trick = deal.currentTrick();
        Seat wonBy = null;
        int trickNo = deal.currentTrickNumber();

        // Between the fourth card and the next lead there is no trick in
        // progress, and showing an empty table then means nobody ever sees
        // the trick they just played into, or who took it. So the finished
        // one stays out until somebody leads the next.
        if (trick.isEmpty() && !deal.getPlays().isEmpty()) {
            List<Trick> played = deal.tricks();
            trick = played.getLast();
            wonBy = deal.lastTrickWinner().orElse(null);
            trickNo = played.size();
        }

        return new BelotPlayView(
                deal.getContract(),
                deal.getDeclarerSeat(),
                deal.getDoubling(),
                belotPlayService.toAct(deal),
                trickNo,
                trick.plays().stream().map(play -> new BelotPlayedCard(play.seat(), play.card())).toList(),
                wonBy,
                seat == null ? List.of() : belotPlayService.legalFor(table, deal, seat),
                seat == null ? List.of() : announcementsFor(table, deal, seat),
                seat == null ? List.of() : belotPlayService.beloteCards(table, deal, seat));
    }

    /** This seat's choices of announcement, as it is sent them. */
    private List<BelotAnnouncement> announcementsFor(BelotGame table, BelotDeal deal, Seat seat) {
        return belotPlayService.announcements(table, deal, seat).stream()
                .map(option -> new BelotAnnouncement(Declarations.key(option),
                        option.stream().map(declaration -> BelotDeclarationView.of(seat, declaration)).toList()))
                .toList();
    }

    /**
     * Whose turn it is and when it runs out.
     *
     * <p>The deadline is sent rather than the seconds left: a client that
     * counts down from a number the server sent drifts, and one that
     * counts to a moment the server sent does not.
     */
    private BelotTurnView turnFor(BelotDeal deal) {
        Optional<Seat> toAct = belotTurnService.toAct(deal);
        if (toAct.isEmpty()) {
            return null;
        }
        // While the table waits for its players no clock runs, so none is sent.
        if (startGate.isHeld(deal.getGame().getId())) {
            return new BelotTurnView(toAct.get(), null, null);
        }
        return new BelotTurnView(toAct.get(), deal.getTurnStartedAt(), belotTurnService.deadline(deal).orElse(null));
    }

    /**
     * The score sheet: every hand that has been counted, oldest first.
     *
     * <p>Sent with the state rather than fetched on demand. A game runs to
     * 151, which is a dozen or so lines — small enough that a second
     * request to keep them in step with the running total would cost more
     * than it saves.
     */
    private List<BelotDealRow> sheetOf(BelotGame table, List<BelotDeal> history) {
        // What is hanging between hands, followed down the sheet as the
        // scorer followed it: a hand that hangs adds to it, the next hand
        // that is decided takes all of it. Worked out from the deals as
        // stored, so a sheet already played says it too.
        int hanging = 0;
        List<BelotDealRow> rows = new ArrayList<>();
        for (BelotDeal played : history) {
            if (played.getResult() == null) {
                continue;
            }
            int carriedIn = 0;
            int leftHanging = 0;
            if (played.getResult() == DealResult.HANGING) {
                hanging = DealScorer.leftHanging(played.getCallerPoints(), played.getOpponentPoints(),
                        played.getDoubling().multiplier(), hanging);
                leftHanging = hanging;
            } else {
                carriedIn = hanging;
                hanging = 0;
            }
            rows.add(rowFor(table, played, carriedIn, leftHanging));
        }
        return List.copyOf(rows);
    }

    /**
     * The last trick of the newest counted hand, if it was played to the end.
     *
     * <p>A thrown-in hand is counted too, but nothing was played in it, so
     * there is no trick to show.
     */
    private BelotTrickView lastTrickOf(List<BelotDeal> history) {
        return history.stream()
                .filter(played -> played.getResult() != null)
                .reduce((older, newer) -> newer)
                .filter(BelotDeal::isPlayedOut)
                .map(played -> new BelotTrickView(
                        played.getDealNumber(),
                        played.tricks().getLast().plays().stream()
                                .map(play -> new BelotPlayedCard(play.seat(), play.card()))
                                .toList(),
                        played.lastTrickWinner().orElse(null)))
                .orElse(null);
    }

    /**
     * One counted hand, as a line of the sheet.
     *
     * <p>The announcements are worked out again from the hands rather than
     * stored: they are a function of what was dealt and what was called, and
     * both of those are on the deal. A game is a dozen hands, so the cost of
     * re-deriving them is a dozen shuffles of a known seed.
     */
    private BelotDealRow rowFor(BelotGame table, BelotDeal played, int carriedIn, int leftHanging) {
        Team caller = played.getDeclarerSeat() == null ? null : Team.of(played.getDeclarerSeat());

        int callerDeclarations = 0;
        int opponentDeclarations = 0;
        if (caller != null) {
            Map<Seat, List<Declaration>> bySeat = belotPlayService.declarationsBySeat(table, played);
            callerDeclarations = belotPlayService.declarationPoints(bySeat, caller);
            opponentDeclarations = belotPlayService.declarationPoints(bySeat, caller.opponent());
        }

        return new BelotDealRow(
                played.getDealNumber(),
                played.getContract(),
                played.getDeclarerSeat(),
                caller,
                played.getDoubling(),
                played.getCallerPoints(),
                played.getOpponentPoints(),
                callerDeclarations,
                opponentDeclarations,
                played.getCallerScore(),
                played.getOpponentScore(),
                played.getResult(),
                belotPlayService.capotBy(played),
                carriedIn,
                leftHanging);
    }

    /**
     * What the table has announced so far.
     *
     * <p>Each announcement appears at the moment it is made at a table, and not
     * before. A sequence or a carré is called out with the player's first card,
     * so it shows as soon as that player has played into the first trick —
     * the other three hear it then, not once the trick is over, which was when
     * this used to send them. Belote is said when the king or the queen of it
     * is laid down, so it shows once one of the two has been played; saying it
     * with the first card would tell the table two cards of a hand that has not
     * shown either.
     *
     * <p>While the hand is on only the kind goes out. Which of two terces is
     * the better one is settled once the cards are down, and the suit and top
     * card it is worked out from would name cards still in somebody's hand.
     */
    private BelotDeclarationsView declarationsFor(BelotGame table, BelotDeal deal) {
        List<BelotPlay> plays = deal.getPlays();
        if (deal.getContract() == null || plays.isEmpty()) {
            return null;
        }

        Map<Seat, List<Declaration>> bySeat = belotPlayService.declarationsBySeat(table, deal);
        boolean settled = deal.getStatus() != BelotDealStatus.PLAYING;

        int firstTrick = plays.getFirst().getTrickNo();
        Set<Seat> playedIntoFirstTrick = plays.stream()
                .filter(play -> play.getTrickNo() == firstTrick)
                .map(BelotPlay::getSeat)
                .collect(Collectors.toSet());

        List<BelotDeclarationView> shown = bySeat.entrySet().stream()
                .flatMap(held -> held.getValue().stream()
                        .filter(declaration -> settled
                                || hasBeenSaid(held.getKey(), declaration, playedIntoFirstTrick, plays))
                        .map(declaration -> settled
                                ? BelotDeclarationView.of(held.getKey(), declaration)
                                : BelotDeclarationView.called(held.getKey(), declaration)))
                .toList();

        if (!settled) {
            return new BelotDeclarationsView(shown, 0, 0);
        }

        return new BelotDeclarationsView(shown,
                belotPlayService.declarationPoints(bySeat, Team.NORTH_SOUTH),
                belotPlayService.declarationPoints(bySeat, Team.EAST_WEST));
    }

    /**
     * What each seat has said out loud so far in this hand, and no more: a
     * sequence or a carré once it has played into the first trick, a belote
     * once its king or queen is on the table. The table hears only the kind
     * of each - the computer is told the same, and takes no more from it.
     */
    public Map<Seat, List<Declaration>> declarationsSaid(BelotGame table, BelotDeal deal) {
        List<BelotPlay> plays = deal.getPlays();
        if (deal.getContract() == null || plays.isEmpty()) {
            return Map.of();
        }
        int firstTrick = plays.getFirst().getTrickNo();
        Set<Seat> playedIntoFirstTrick = plays.stream()
                .filter(play -> play.getTrickNo() == firstTrick)
                .map(BelotPlay::getSeat)
                .collect(Collectors.toSet());
        Map<Seat, List<Declaration>> said = new EnumMap<>(Seat.class);
        belotPlayService.declarationsBySeat(table, deal).forEach((seat, held) -> said.put(seat, held.stream()
                .filter(declaration -> hasBeenSaid(seat, declaration, playedIntoFirstTrick, plays))
                .toList()));
        return said;
    }

    /** Whether this seat has reached the point at which it says this out loud. */
    private static boolean hasBeenSaid(Seat seat, Declaration declaration,
                                       Set<Seat> playedIntoFirstTrick, List<BelotPlay> plays) {
        if (declaration.kind() == DeclarationKind.BELOTE) {
            return plays.stream().anyMatch(play -> play.getSeat() == seat
                    && play.getSuit() == declaration.suit()
                    && (play.getRank() == Rank.KING || play.getRank() == Rank.QUEEN));
        }
        return playedIntoFirstTrick.contains(seat);
    }
}
