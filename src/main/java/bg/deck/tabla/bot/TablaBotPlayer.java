package bg.deck.tabla.bot;

import bg.deck.tabla.model.event.TablaTurnMoved;
import jakarta.annotation.PreDestroy;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plays the computer's seat, at the pace of a person: it hears that a turn
 * moved, waits as if looking at the board, and then does one thing at a
 * time - its die of the opening, the roll, each checker on its own, the end
 * of the turn - with a short pause between, so the player watches the move
 * happen rather than a board that jumps.
 *
 * <p>One sequence per game at a time: a turn moving while the computer is
 * already acting at that game - its own roll announces one - is left to the
 * sequence under way. After a restart the turn timers are set again, which
 * announces every live game, so a computer whose turn it was carries on.
 * If anything goes wrong it stops, and the turn clock does what it does for
 * any player who does not act.
 */
@Log4j2
@Component
public class TablaBotPlayer {

    private final TablaBotMoves moves;
    // A few threads, so one game's long think holds up no other. A game's
    // own steps still run one after another: the next is scheduled only once
    // the last is done, and `acting` lets one sequence run per game.
    private final AtomicInteger threads = new AtomicInteger();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(TablaBotConstants.THREADS, runnable -> {
        Thread thread = new Thread(runnable, "tabla-bot-" + threads.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    private final Set<UUID> acting = ConcurrentHashMap.newKeySet();

    public TablaBotPlayer(TablaBotMoves moves) {
        this.moves = moves;
    }

    /** After the change is committed, so the computer reads the position it was made in. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onTurnMoved(TablaTurnMoved event) {
        if (!acting.contains(event.gameId()) && moves.mustAct(event.gameId())) {
            start(event.gameId(), moves.firstTurnAfterOpening(event.gameId())
                    ? pause(TablaBotConstants.OPENING_WON_MIN_MS, TablaBotConstants.OPENING_WON_MAX_MS)
                    : pause(TablaBotConstants.THINK_MIN_MS, TablaBotConstants.THINK_MAX_MS));
        }
    }

    private void start(UUID gameId, long delayMs) {
        if (acting.add(gameId)) {
            scheduler.schedule(() -> act(gameId), delayMs, TimeUnit.MILLISECONDS);
        }
    }

    private void act(UUID gameId) {
        boolean more;
        try {
            more = moves.step(gameId);
        } catch (RuntimeException e) {
            log.warn("The computer could not act at табла game {}", gameId, e);
            more = false;
        }
        if (more) {
            scheduler.schedule(() -> act(gameId),
                    nextPause(gameId), TimeUnit.MILLISECONDS);
            return;
        }
        acting.remove(gameId);
        // Its own last action may have given it something to do again - the
        // opening tied, and its die is to be thrown once more.
        try {
            if (moves.mustAct(gameId)) {
                start(gameId, nextPause(gameId));
            }
        } catch (RuntimeException e) {
            log.warn("The computer could not look at табла game {}", gameId, e);
        }
    }

    /** The pause before its next step: longer when it is only to say it has no move. */
    private long nextPause(UUID gameId) {
        try {
            if (moves.passing(gameId)) {
                return pause(TablaBotConstants.PASS_MIN_MS, TablaBotConstants.PASS_MAX_MS);
            }
            // It threw the die that decided the opening, and won it.
            if (moves.firstTurnAfterOpening(gameId)) {
                return pause(TablaBotConstants.OPENING_WON_MIN_MS, TablaBotConstants.OPENING_WON_MAX_MS);
            }
        } catch (RuntimeException e) {
            log.warn("The computer could not look at табла game {}", gameId, e);
        }
        return pause(TablaBotConstants.STEP_MIN_MS, TablaBotConstants.STEP_MAX_MS);
    }

    private static long pause(int min, int max) {
        return ThreadLocalRandom.current().nextLong(min, max + 1L);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }
}
