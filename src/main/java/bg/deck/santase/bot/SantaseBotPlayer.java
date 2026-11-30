package bg.deck.santase.bot;

import bg.deck.santase.model.event.SantaseTurnMoved;
import jakarta.annotation.PreDestroy;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plays the computer's seat, at the pace of a person: it hears that a turn
 * moved, waits as if looking at its cards, and then does one thing at a time
 * - an exchange, an announcement, the card - with a pause between, longer
 * after a trick it took and longest after a deal, so the player sees each
 * happen.
 *
 * <p>One sequence per game at a time: a turn moving while the computer is
 * already acting at that game - its own actions announce them - is left to
 * the sequence under way. After a restart the turn timers are set again,
 * which announces every live game, so a computer whose turn it was carries
 * on. If anything goes wrong it stops, and the turn clock does what it does
 * for any player who does not act.
 */
@Log4j2
@Component
public class SantaseBotPlayer {

    private final SantaseBotMoves moves;
    // A few threads, so one game's long think holds up no other. A game's
    // own steps still run one after another: the next is scheduled only once
    // the last is done, and `acting` lets one sequence run per game.
    private final AtomicInteger threads = new AtomicInteger();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(SantaseBotConstants.THREADS, runnable -> {
        Thread thread = new Thread(runnable, "santase-bot-" + threads.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    private final Set<UUID> acting = ConcurrentHashMap.newKeySet();

    public SantaseBotPlayer(SantaseBotMoves moves) {
        this.moves = moves;
    }

    /** After the change is committed, so the computer reads the position it was made in. */
    @TransactionalEventListener(fallbackExecution = true)
    public void onTurnMoved(SantaseTurnMoved event) {
        if (!acting.contains(event.gameId()) && moves.mustAct(event.gameId())) {
            start(event.gameId(), moves.firstPause(event.gameId()));
        }
    }

    private void start(UUID gameId, long delayMs) {
        if (acting.add(gameId)) {
            scheduler.schedule(() -> act(gameId), delayMs, TimeUnit.MILLISECONDS);
        }
    }

    private void act(UUID gameId) {
        long next;
        try {
            next = moves.step(gameId);
        } catch (RuntimeException e) {
            log.warn("The computer could not act at сантасе game {}", gameId, e);
            next = 0;
        }
        if (next > 0) {
            scheduler.schedule(() -> act(gameId), next, TimeUnit.MILLISECONDS);
            return;
        }
        acting.remove(gameId);
        // A turn may have come to it while it was acting, announced while the
        // sequence was still under way.
        try {
            if (moves.mustAct(gameId)) {
                start(gameId, moves.firstPause(gameId));
            }
        } catch (RuntimeException e) {
            log.warn("The computer could not look at сантасе game {}", gameId, e);
        }
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }
}
