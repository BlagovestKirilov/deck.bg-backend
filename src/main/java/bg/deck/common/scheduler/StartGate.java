package bg.deck.common.scheduler;

import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Holds a new game until everyone at it is there.
 *
 * <p>A game is made the moment its players are found, but a player is at the
 * table only once their screen is connected and has shown who they are playing
 * against. Until each person at the game has said so, the game is held: no
 * clock runs and no computer moves. Then the game's own start is called — the
 * first clock set from that moment.
 *
 * <p>Nobody can hold a table for ever: whoever is still missing after
 * {@link #LONGEST} did not come, and the game's own no-show is called with
 * their names instead of its start. What that means — who wins, what is
 * written down — is the game's to decide. The names are kept for
 * {@link #REMEMBERED} so the screens can say why the game ended.
 *
 * <p>Only in memory. A game held when the server stops is not held after it
 * starts again, and is played on its stored clock — which is what a game that
 * had already started would do.
 */
@Log4j2
@Component
public class StartGate {

    /** The longest a game waits for a player who has not come. */
    public static final Duration LONGEST = Duration.ofSeconds(10);

    /** How long who did not come is kept, for the screens to be told. */
    static final Duration REMEMBERED = Duration.ofHours(1);

    private final ScheduledExecutorService scheduler;
    private final ExecutorService virtualThreadExecutor;
    private final Duration longest;

    private final Map<UUID, Held> held = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> absent = new ConcurrentHashMap<>();

    @Autowired
    public StartGate(ScheduledExecutorService scheduler, ExecutorService virtualThreadExecutor) {
        this(scheduler, virtualThreadExecutor, LONGEST);
    }

    StartGate(ScheduledExecutorService scheduler, ExecutorService virtualThreadExecutor, Duration longest) {
        this.scheduler = scheduler;
        this.virtualThreadExecutor = virtualThreadExecutor;
        this.longest = longest;
    }

    /**
     * Holds this game until each of {@code people} is ready, then runs
     * {@code start}. With nobody to wait for — a game of computers — it starts
     * at once. If someone has still not come after {@link #LONGEST},
     * {@code noShow} runs instead, with the names of those missing.
     */
    public void hold(UUID gameId, Collection<String> people, Runnable start, Consumer<Set<String>> noShow) {
        Set<String> waitingFor = ConcurrentHashMap.newKeySet();
        waitingFor.addAll(people);
        if (waitingFor.isEmpty()) {
            virtualThreadExecutor.submit(start);
            return;
        }
        ScheduledFuture<?> giveUp = scheduler.schedule(
                () -> virtualThreadExecutor.submit(() -> open(gameId, true)),
                longest.toMillis(), TimeUnit.MILLISECONDS);
        held.put(gameId, new Held(waitingFor, start, noShow, giveUp));
    }

    /** True while this game waits for a player. */
    public boolean isHeld(UUID gameId) {
        return held.containsKey(gameId);
    }

    /** Who did not come to this game in time; empty for a game everyone came to. */
    public Set<String> absentFrom(UUID gameId) {
        return absent.getOrDefault(gameId, Set.of());
    }

    /** This player is at the table. The last one to be starts the game. */
    public void ready(UUID gameId, String username) {
        Held game = held.get(gameId);
        if (game == null) {
            return;
        }
        game.waitingFor().remove(username);
        if (game.waitingFor().isEmpty()) {
            open(gameId, false);
        }
    }

    /**
     * Lets the game go, once: the entry is taken out before the start or the
     * no-show runs, so a state sent from either already says the game is no
     * longer waiting — and, for a no-show, who did not come.
     */
    private void open(UUID gameId, boolean timedOut) {
        Held game = held.remove(gameId);
        if (game == null) {
            return;
        }
        game.giveUp().cancel(false);
        Set<String> missing = Set.copyOf(game.waitingFor());
        try {
            if (timedOut && !missing.isEmpty()) {
                log.info("Game {}: {} did not come in {}s", gameId, missing, longest.toSeconds());
                absent.put(gameId, missing);
                scheduler.schedule(() -> absent.remove(gameId), REMEMBERED.toMillis(), TimeUnit.MILLISECONDS);
                game.noShow().accept(missing);
            } else {
                game.start().run();
            }
        } catch (RuntimeException ex) {
            log.error("Could not start game {}", gameId, ex);
        }
    }
}
