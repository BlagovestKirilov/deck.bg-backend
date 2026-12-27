package bg.deck.tabla.service;

import bg.deck.common.scheduler.StartGate;
import bg.deck.common.enums.Reaction;
import bg.deck.common.service.ReactionService;
import bg.deck.common.constant.LogConstants;
import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.exception.PlayerInactivitySurrenderException;
import bg.deck.tabla.exception.TablaException;
import bg.deck.tabla.model.TablaGame;
import bg.deck.tabla.model.TablaSeat;
import bg.deck.tabla.model.TablaGameState;
import bg.deck.tabla.model.request.MoveRequest;
import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.tabla.engine.BackgammonRules;
import bg.deck.tabla.engine.BoardState;
import bg.deck.tabla.engine.Dice;
import bg.deck.tabla.engine.Hop;
import bg.deck.tabla.enums.Side;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.util.AuthenticatedUser;
import bg.deck.common.service.WebSocketService;

/**
 * Обикновена табла — the request-facing operations.
 *
 * <p>The turn is applied <em>incrementally</em>: roll, then one hop per request
 * with undo available, then confirm. That matches every existing endpoint's
 * shape, lets the opponent watch checkers move rather than teleport, and keeps
 * the database authoritative so a refresh mid-turn restores exactly.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class TablaService {

    /** The game's code: in the availability table, on the profile, and in the search topic. */
    public static final String TABLA = "TABLA";

    private static final int MAX_INACTIVITY = 3;

    private final TablaUtilService tablaUtilService;
    private final TablaDiceService diceService;
    private final TablaSeatService tablaSeatService;
    private final TablaTurnTimer tablaTurnTimer;
    private final WebSocketService webSocketService;
    private final AvailabilityService availabilityService;
    private final ReactionService reactionService;
    private final StartGate startGate;

    private final Queue<String> matchQueue = new ConcurrentLinkedQueue<>();
    /** When each player in the queue joined it - what a ranked game against the computer is offered after. */
    private final Map<String, Instant> searchingSince = new ConcurrentHashMap<>();

    /* ------------------------------------------------------------------
       Matchmaking
       ------------------------------------------------------------------ */

    /**
     * Points a player who opens табла back at the game they are already in.
     *
     * @return the game's id, if they have one. It is also sent on their search
     *         topic, exactly as a search with a game in progress sends it, for
     *         a client that still waits for it there.
     */
    public Optional<UUID> resumeActiveGame() {
        String username = AuthenticatedUser.username();
        Optional<UUID> gameId = tablaUtilService.activeGameId(username);
        gameId.ifPresent(id -> webSocketService.notifyGameSearch(username, TABLA, SearchGameResponse.started(id)));
        return gameId;
    }

    public void searchGame() {
        String username = AuthenticatedUser.username();

        // Nobody joins the queue for a game they are not being offered.
        // Only the start is gated: switching табла off stops new games and
        // lets the tables already being played finish.
        availabilityService.requireAvailable(TABLA, username);

        if (!tablaUtilService.checkIfUserExistsAndIsAvailable(username)) {
            return;
        }

        if (matchQueue.contains(username)) {
            webSocketService.notifyGameSearch(username, TABLA, SearchGameResponse.waiting());
            return;
        }

        String waiting = matchQueue.poll();

        if (waiting == null) {
            matchQueue.offer(username);
            searchingSince.putIfAbsent(username, Instant.now());
            webSocketService.notifyGameSearch(username, TABLA, SearchGameResponse.waiting());
            return;
        }

        searchingSince.remove(waiting);
        TablaSeat first = tablaSeatService.newSeatFor(waiting);
        TablaSeat second = tablaSeatService.newSeatFor(username);

        TablaGame game = tablaUtilService.startGame(first, second);
        log.info("Табла match: {} vs {} ({})", waiting, username, game.getId());

        webSocketService.notifyGameSearch(List.of(waiting, username), TABLA,
                SearchGameResponse.started(game.getId()));
        tablaTurnTimer.start(game);
    }

    /**
     * Two friends' game, from an accepted challenge: a game that counts for
     * neither. Either is taken out of the search queue first; a player who
     * has sat down at another game meanwhile stops it.
     *
     * @return the new game's id
     */
    public UUID startFriendly(String challenger, String challenged) {
        cancelSearch(challenger);
        cancelSearch(challenged);
        if (!tablaUtilService.checkIfUserExistsAndIsAvailable(challenger)
                || !tablaUtilService.checkIfUserExistsAndIsAvailable(challenged)) {
            throw new BadRequestException(ExceptionConstants.CHALLENGE_PLAYER_BUSY);
        }

        TablaSeat first = tablaSeatService.newSeatFor(challenger);
        TablaSeat second = tablaSeatService.newSeatFor(challenged);
        TablaGame game = tablaUtilService.startGame(first, second, true);
        log.info("Friendly табла: {} vs {} ({})", challenger, challenged, game.getId());

        webSocketService.notifyGameSearch(List.of(challenger, challenged), TABLA,
                SearchGameResponse.started(game.getId()));
        tablaTurnTimer.start(game);
        return game.getId();
    }

    /** True while this player waits in the search queue for an opponent. */
    public boolean isSearching(String username) {
        return matchQueue.contains(username);
    }

    /** How many players are waiting for an opponent now. */
    public long searchingCount() {
        return matchQueue.size();
    }

    public void cancelSearch(String username) {
        matchQueue.remove(username);
        searchingSince.remove(username);
    }

    /** How long this player has been waiting in the queue, if they are in it. */
    public Optional<Duration> searchingFor(String username) {
        Instant since = matchQueue.contains(username) ? searchingSince.get(username) : null;
        return Optional.ofNullable(since).map(start -> Duration.between(start, Instant.now()));
    }

    public void getState() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        tablaUtilService.push(game, username);
    }

    /* ------------------------------------------------------------------
       The turn
       ------------------------------------------------------------------ */

    /**
     * This player's screen is connected and has shown who they are playing:
     * the game starts once both have said so.
     */
    public void ready(String username) {
        tablaUtilService.findActive(username)
                .ifPresent(game -> startGate.ready(game.getId(), username));
    }

    /**
     * This player's die of the opening roll. Either player may throw, in any
     * order; the second die settles it (see TablaUtilService#settleOpening).
     */
    @Transactional
    public void openingThrow() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        openingThrowFor(game, game.getPlayerByUsername(username));
    }

    /**
     * A seat's die of the opening roll. The player's own request comes here;
     * so does the computer, which plays a seat by its game rather than by a
     * signed-in name.
     */
    @Transactional
    public void openingThrowFor(TablaGame game, TablaSeat player) {
        if (startGate.isHeld(game.getId())) {
            throw new BadRequestException(ExceptionConstants.GAME_NOT_STARTED);
        }
        if (!tablaUtilService.isOpening(game)) {
            throw TablaException.openingOver();
        }

        if (tablaUtilService.openingThrow(game, player)) {
            tablaTurnTimer.update(game);
        }
        tablaUtilService.pushToBoth(game);
    }

    @Transactional
    public void roll() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        rollFor(game, game.getPlayerByUsername(username));
    }

    /** A seat rolls its dice: the player's request, or the computer's turn. */
    @Transactional
    public void rollFor(TablaGame game, TablaSeat player) {
        TablaGameState state = game.getState();
        requireInTurn(game, player);

        if (state.isRolled()) {
            throw TablaException.diceAlreadyRolled();
        }

        Dice dice = diceService.roll(game.getServerSeed(), game.getId(), state.getTurnIndex());
        state.setTurnIndex(state.getTurnIndex() + 1);
        tablaUtilService.placeDice(game, player, dice);
        tablaTurnTimer.update(game);

        // A completely blocked roll used to pass the turn in the same request,
        // which wiped the dice before either player could see what was thrown.
        // The turn now stays open with noMovesAvailable set; the player passes it
        // with confirm() — usedDiceCount and maxDiceUsable are both 0, so the
        // completeness check accepts it.
        tablaUtilService.pushToBoth(game);
    }

    @Transactional
    public void move(MoveRequest request) {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        moveFor(game, game.getPlayerByUsername(username), request.from(), request.die());
    }

    /** A seat plays one checker by one die: the player's request, or the computer's turn. */
    @Transactional
    public void moveFor(TablaGame game, TablaSeat player, int from, int die) {
        TablaGameState state = game.getState();
        requireInTurn(game, player);

        if (!state.isRolled()) {
            throw TablaException.diceNotRolled();
        }

        Side side = tablaUtilService.sideOf(game, player);
        BoardState board = state.boardState();
        int[] remaining = state.remainingDiceValues();
        int used = state.usedDiceCount();

        // The destination is derived here rather than taken from the request, so
        // a client cannot desync the board by sending a mismatched 'to'.
        Hop hop = BackgammonRules
                .legalTurnHops(board, side, remaining, used, state.getMaxDiceUsable())
                .stream()
                .filter(h -> h.from() == from && h.die() == die)
                .findFirst()
                .orElseThrow(TablaException::illegalHop);

        BoardState after = BackgammonRules.apply(board, side, hop);
        state.setBoardState(after);
        state.setRemainingDiceValues(Dice.without(remaining, hop.die()));

        List<Hop> pending = state.pendingHopList();
        pending.add(hop);
        state.setPendingHopList(pending);

        // The last checker is off: the game is won there and then. Nothing is
        // left to think over, and a won game must not wait for a tap - or be
        // lost on the clock for want of one.
        if (BackgammonRules.isFinished(after, side)) {
            finishWon(game, pending);
            return;
        }

        // Deliberately no clock extension: a player could otherwise stall forever
        // by moving and undoing. One turn budget covers the whole turn.
        //
        // Any other turn is NOT ended here even when the last die has been played.
        // Auto-confirming meant the final hop could never be undone; the player
        // now sees the finished position and commits it with confirm(). Stalling
        // is not a risk because the turn clock keeps running throughout.
        tablaUtilService.pushToBoth(game);
    }

    @Transactional
    public void undo() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        TablaGameState state = game.getState();
        TablaSeat player = requireInTurn(game, game.getPlayerByUsername(username));

        List<Hop> pending = state.pendingHopList();
        if (pending.isEmpty()) {
            throw TablaException.nothingToUndo();
        }

        // Replay from the turn-start snapshot rather than inverse-applying the
        // last hop: undoing a hit would otherwise have to remember whether the
        // destination held exactly one enemy checker.
        pending.removeLast();
        Side side = tablaUtilService.sideOf(game, player);
        BoardState board = state.turnStartBoardState();
        int[] remaining = new Dice(state.getDie1(), state.getDie2()).values();

        for (Hop hop : pending) {
            board = BackgammonRules.apply(board, side, hop);
            remaining = Dice.without(remaining, hop.die());
        }

        state.setBoardState(board);
        state.setRemainingDiceValues(remaining);
        state.setPendingHopList(pending);

        tablaUtilService.pushToBoth(game);
    }

    @Transactional
    public void confirm() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        confirmFor(game, game.getPlayerByUsername(username));
    }

    /** A seat ends its turn: the player's request, or the computer's turn. */
    @Transactional
    public void confirmFor(TablaGame game, TablaSeat player) {
        requireInTurn(game, player);
        confirmInternal(game, game.getState(), tablaUtilService.sideOf(game, player));
    }

    private void confirmInternal(TablaGame game, TablaGameState state, Side side) {
        if (state.usedDiceCount() != state.getMaxDiceUsable()) {
            throw TablaException.turnNotComplete(state.usedDiceCount(), state.getMaxDiceUsable());
        }

        if (BackgammonRules.isFinished(state.boardState(), side)) {
            finishWon(game, List.of());
            return;
        }

        endTurn(game);
    }

    /**
     * The player on turn has borne off their last checker.
     *
     * @param played the turn's hops, left on the finished game so that both
     *               screens can show the last checker going off
     */
    private void finishWon(TablaGame game, List<Hop> played) {
        TablaGameState state = game.getState();
        TablaSeat winner = state.getInTurnPlayer();
        state.clearTurn();
        state.setPendingHopList(played);
        tablaUtilService.finishGame(game, winner, false);
        tablaTurnTimer.cancel(game.getId());
    }

    private void endTurn(TablaGame game) {
        TablaGameState state = game.getState();
        TablaSeat next = game.getOpponent(state.getInTurnPlayer());

        state.clearTurn();
        state.setInTurnPlayer(next);

        tablaTurnTimer.update(game);
        tablaUtilService.pushToBoth(game);
    }

    /* ------------------------------------------------------------------
       Leaving and timing out
       ------------------------------------------------------------------ */

    @Transactional
    /** A reaction to the table: both players see it. */
    public void react(Reaction reaction) {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        reactionService.send(username,
                List.of(game.getFirstPlayer().getUsername(), game.getSecondPlayer().getUsername()), reaction);
    }

    public void surrender() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);

        if (game.getWinner() != null) {
            return;
        }

        TablaSeat opponent = game.getOpponentPlayerByUsername(username);
        tablaUtilService.finishGame(game, opponent, true);
        tablaTurnTimer.cancel(game.getId());
    }

    @Transactional
    public void reportInactivity() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        // Deliberately unguarded: the client reads a 400 here as "allowance
        // spent" and forfeits, so a report racing the end of a turn must not
        // be refused.
        TablaSeat player = game.getPlayerByUsername(username);
        // No clock runs while the game waits for its players: nothing to
        // miss. Answered as an accepted report, never a refusal.
        if (startGate.isHeld(game.getId())) {
            return;
        }

        int count = (player.getInactivityCount() == null ? 0 : player.getInactivityCount()) + 1;
        player.setInactivityCount(count);

        log.info(LogConstants.PLAYER_INACTIVITY_TIMEOUT, username, game.getId(), count);

        if (count >= MAX_INACTIVITY) {
            log.warn(LogConstants.PLAYER_FORCED_SURRENDER_BY_INACTIVITY, username, game.getId());
            throw new PlayerInactivitySurrenderException();
        }

        // Re-arm against the persisted deadline. The deadline itself is NOT
        // pushed out here: the player is now inside the warning window and only
        // pressing Continue (extendTime) buys them a fresh turn.
        tablaTurnTimer.update(game);
        tablaUtilService.pushToBoth(game);
    }

    @Transactional
    public void extendTime() {
        String username = AuthenticatedUser.username();
        TablaGame game = tablaUtilService.findActiveGame(username);
        requireToAct(game, username);

        game.getState().extendNextMoveTime();
        tablaTurnTimer.update(game);
        tablaUtilService.pushToBoth(game);
    }

    /** On turn, or in the opening with their die still to throw. */
    private TablaSeat requireToAct(TablaGame game, String username) {
        TablaSeat player = game.getPlayerByUsername(username);
        if (!tablaUtilService.mustAct(game, player)) {
            throw TablaException.notYourTurn();
        }
        return player;
    }

    private TablaSeat requireInTurn(TablaGame game, TablaSeat player) {
        if (!game.getState().isInTurn(player)) {
            throw TablaException.notYourTurn();
        }
        return player;
    }
}
