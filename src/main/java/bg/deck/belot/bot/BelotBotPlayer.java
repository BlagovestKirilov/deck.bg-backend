package bg.deck.belot.bot;

import bg.deck.belot.model.event.BelotTurnClock;
import jakarta.annotation.PreDestroy;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Plays the computers' seats, at the pace of a person: it hears that a
 * table's clock was set, and if the seat now to act is a computer's it waits
 * as that player would - never before the cut, the deal or the trick being
 * taken has been shown - and then cuts, bids or plays.
 *
 * <p>One step per table at a time. Every step tells the table, which sets the
 * clock again; a clock set while a step is still under way is left to that
 * step, which looks at the table once more when it is done. After a restart
 * the turn timers are set again, which announces every live table, so a
 * computer whose turn it was carries on. If a step fails it tries again
 * shortly; should that fail too, the table's clock plays the seat as it does
 * for anyone who does not act.
 */
@Log4j2
@Component
public class BelotBotPlayer {

    private final BelotBotMoves moves;
    // A few threads, so one table's long think holds up no other. A table's
    // own steps still run one after another: `acting` lets one run per table.
    private final AtomicInteger threads = new AtomicInteger();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(BelotBotConstants.THREADS, runnable -> {
        Thread thread = new Thread(runnable, "belot-bot-" + threads.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    });
    private final Set<UUID> acting = ConcurrentHashMap.newKeySet();

    public BelotBotPlayer(BelotBotMoves moves) {
        this.moves = moves;
    }

    /** After the change is committed, so the computer reads the table it was made at. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onClockSet(BelotTurnClock clock) {
        if (clock.isRunning()) {
            look(clock.tableId());
        }
    }

    /** If a computer is to act at this table, and none is acting there, it will. */
    private void look(UUID tableId) {
        if (acting.contains(tableId)) {
            return;
        }
        OptionalLong wait;
        try {
            wait = moves.waitBeforeActing(tableId);
        } catch (RuntimeException e) {
            log.warn("The computer could not look at belot table {}", tableId, e);
            return;
        }
        if (wait.isPresent() && acting.add(tableId)) {
            scheduler.schedule(() -> act(tableId, true), wait.getAsLong(), TimeUnit.MILLISECONDS);
        }
    }

    private void act(UUID tableId, boolean mayRetry) {
        try {
            moves.step(tableId);
        } catch (RuntimeException e) {
            log.warn("The computer could not act at belot table {}", tableId, e);
            if (mayRetry) {
                scheduler.schedule(() -> act(tableId, false), BelotBotConstants.RETRY_MS, TimeUnit.MILLISECONDS);
                return;
            }
        }
        acting.remove(tableId);
        // The step set the clock again while it was still under way: look now.
        look(tableId);
    }

    @PreDestroy
    void stop() {
        scheduler.shutdownNow();
    }
}
