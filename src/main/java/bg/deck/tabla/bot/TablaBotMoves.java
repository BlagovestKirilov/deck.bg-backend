package bg.deck.tabla.bot;

import bg.deck.tabla.engine.BoardState;
import bg.deck.tabla.engine.Hop;
import bg.deck.tabla.model.TablaGame;
import bg.deck.tabla.model.TablaGameState;
import bg.deck.tabla.model.TablaSeat;
import bg.deck.tabla.service.TablaService;
import bg.deck.tabla.service.TablaUtilService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The computer's actions at one game, one at a time: throw its die of the
 * opening, roll, move one checker, end the turn. Each goes through the same
 * {@link TablaService} methods a player's request does, so it is checked by
 * the same rules and shown on the board the same way.
 *
 * <p>A bean of its own so each action runs in its own transaction, called
 * from {@link TablaBotPlayer}'s scheduler.
 */
@Component
public class TablaBotMoves {

    private final TablaService tablaService;
    private final TablaUtilService tablaUtilService;
    private final Random random = new Random();

    /** The rest of the turn the computer chose when it rolled, per game. */
    private final Map<UUID, Deque<Hop>> plans = new ConcurrentHashMap<>();

    public TablaBotMoves(TablaService tablaService, TablaUtilService tablaUtilService) {
        this.tablaService = tablaService;
        this.tablaUtilService = tablaUtilService;
    }

    /**
     * True when the computer has just won the opening throw: its turn, the
     * opening's dice on the table, nothing played, the board as it was set.
     */
    @Transactional(readOnly = true)
    public boolean firstTurnAfterOpening(UUID gameId) {
        return tablaUtilService.findGameById(gameId)
                .map(game -> {
                    TablaGameState state = game.getState();
                    return botSeatOf(game).filter(bot -> mustAct(game, bot)).isPresent()
                            && !tablaUtilService.isOpening(game)
                            && state.isRolled() && state.usedDiceCount() == 0
                            && BoardState.initial().encode().equals(state.getBoard());
                })
                .orElse(false);
    }

    /** True when the computer has rolled and has no move: all that is left is to hand the turn over. */
    @Transactional(readOnly = true)
    public boolean passing(UUID gameId) {
        return tablaUtilService.findGameById(gameId)
                .map(game -> {
                    TablaGameState state = game.getState();
                    return botSeatOf(game).filter(bot -> mustAct(game, bot)).isPresent()
                            && !tablaUtilService.isOpening(game)
                            && state.isRolled() && state.getMaxDiceUsable() == 0;
                })
                .orElse(false);
    }

    /** True when this game has a computer seat that has something to do now. */
    @Transactional(readOnly = true)
    public boolean mustAct(UUID gameId) {
        return tablaUtilService.findGameById(gameId)
                .map(game -> botSeatOf(game).filter(bot -> mustAct(game, bot)).isPresent())
                .orElse(false);
    }

    /**
     * Does the computer's next action at this game, if it has one.
     *
     * @return whether it still has something to do after it
     */
    @Transactional
    public boolean step(UUID gameId) {
        TablaGame game = tablaUtilService.findGameById(gameId).orElse(null);
        if (game == null) {
            return false;
        }
        Optional<TablaSeat> seat = botSeatOf(game);
        if (seat.isEmpty() || !mustAct(game, seat.get())) {
            plans.remove(gameId);
            return false;
        }
        TablaSeat bot = seat.get();
        TablaGameState state = game.getState();

        if (tablaUtilService.isOpening(game)) {
            tablaService.openingThrowFor(game, bot);
        } else if (!state.isRolled()) {
            plans.remove(gameId);
            tablaService.rollFor(game, bot);
        } else if (state.usedDiceCount() < state.getMaxDiceUsable()) {
            Hop hop = nextHop(game, bot);
            tablaService.moveFor(game, bot, hop.from(), hop.die());
            if (game.getWinner() != null) {
                plans.remove(gameId);
            }
        } else {
            // All the dice played, or none could be: the turn is handed over.
            plans.remove(gameId);
            tablaService.confirmFor(game, bot);
        }
        return game.getWinner() == null && mustAct(game, bot);
    }

    /**
     * The next checker of the turn it chose. Chosen once, when the dice are
     * first played; chosen again only if the position no longer allows it.
     */
    private Hop nextHop(TablaGame game, TablaSeat bot) {
        TablaGameState state = game.getState();
        var legal = tablaUtilService.legalHops(game, bot);
        Deque<Hop> plan = plans.get(game.getId());
        if (plan == null || plan.isEmpty() || !legal.contains(plan.peekFirst())) {
            plan = new ArrayDeque<>(TablaBotBrain.chooseTurn(state.boardState(),
                    tablaUtilService.sideOf(game, bot), state.remainingDiceValues(), state.usedDiceCount(),
                    state.getMaxDiceUsable(), random));
            plans.put(game.getId(), plan);
        }
        return plan.isEmpty() ? legal.getFirst() : plan.pollFirst();
    }

    private boolean mustAct(TablaGame game, TablaSeat bot) {
        return game.getWinner() == null && tablaUtilService.mustAct(game, bot);
    }

    private static Optional<TablaSeat> botSeatOf(TablaGame game) {
        if (game.getFirstPlayer().isBot()) {
            return Optional.of(game.getFirstPlayer());
        }
        return game.getSecondPlayer().isBot() ? Optional.of(game.getSecondPlayer()) : Optional.empty();
    }
}
