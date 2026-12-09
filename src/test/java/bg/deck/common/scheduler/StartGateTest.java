package bg.deck.common.scheduler;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Holding a new game until everyone is at the table")
class StartGateTest {

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService virtualThreads = Executors.newVirtualThreadPerTaskExecutor();
    private final StartGate gate = new StartGate(scheduler, virtualThreads);
    private final UUID game = UUID.randomUUID();

    @AfterEach
    void stop() {
        scheduler.shutdownNow();
        virtualThreads.shutdownNow();
    }

    @Test
    @DisplayName("waits for every player, then starts once")
    void startsWhenAllAreReady() {
        AtomicInteger started = new AtomicInteger();
        gate.hold(game, List.of("petko91", "ninja2011"), started::incrementAndGet, absent -> { });

        gate.ready(game, "petko91");
        assertThat(gate.isHeld(game)).isTrue();
        assertThat(started).hasValue(0);

        gate.ready(game, "ninja2011");
        assertThat(gate.isHeld(game)).isFalse();
        assertThat(started).hasValue(1);

        gate.ready(game, "ninja2011");
        assertThat(started).as("a second ready starts nothing again").hasValue(1);
    }

    @Test
    @DisplayName("a player at no held game changes nothing")
    void strangersAreIgnored() {
        AtomicInteger started = new AtomicInteger();
        gate.hold(game, List.of("petko91"), started::incrementAndGet, absent -> { });

        gate.ready(game, "gosho");
        gate.ready(UUID.randomUUID(), "petko91");

        assertThat(gate.isHeld(game)).isTrue();
        assertThat(started).hasValue(0);
    }

    @Test
    @DisplayName("a game with nobody to wait for starts at once")
    void nobodyToWaitFor() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        gate.hold(game, List.of(), started::countDown, absent -> { });

        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(gate.isHeld(game)).isFalse();
    }

    @Test
    @DisplayName("the game is reported as started before its start runs")
    void startSeesTheGameUnderway() {
        AtomicInteger heldDuringStart = new AtomicInteger(-1);
        gate.hold(game, List.of("petko91"), () -> heldDuringStart.set(gate.isHeld(game) ? 1 : 0),
                absent -> { });

        gate.ready(game, "petko91");

        assertThat(heldDuringStart).hasValue(0);
    }

    @Test
    @DisplayName("whoever has not come in time is named, and the game does not start")
    void noShowNamesTheMissing() throws InterruptedException {
        StartGate quick = new StartGate(scheduler, virtualThreads, Duration.ofMillis(100));
        AtomicInteger started = new AtomicInteger();
        AtomicReference<Set<String>> missing = new AtomicReference<>();
        CountDownLatch ended = new CountDownLatch(1);
        quick.hold(game, List.of("petko91", "ninja2011"), started::incrementAndGet, absent -> {
            missing.set(absent);
            ended.countDown();
        });

        quick.ready(game, "petko91");

        assertThat(ended.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(missing.get()).containsExactly("ninja2011");
        assertThat(started).hasValue(0);
        assertThat(quick.isHeld(game)).isFalse();
        assertThat(quick.absentFrom(game)).containsExactly("ninja2011");

        quick.ready(game, "ninja2011");
        assertThat(started).as("coming late starts nothing").hasValue(0);
    }
}
