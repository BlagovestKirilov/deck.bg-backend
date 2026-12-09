package bg.deck.santase;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.santase.model.SantaseGame;
import bg.deck.common.model.TurnClock;
import bg.deck.common.scheduler.DeadlineTimer;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.service.SantaseDealService;
import bg.deck.santase.service.SantaseTableService;
import bg.deck.santase.service.SantaseTurnTimer;
import bg.deck.santase.service.WebSocketUtilService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Santase's turn timer, against a real scheduler.
 *
 * <p>The case that mattered: a client sent its timeout twice at once, the
 * player then pressed "Continue", and was surrendered anyway at the deadline
 * "Continue" had moved — by a timer the second re-arm had orphaned.
 */
@DisplayName("Santase's turn timer")
class SantaseTurnTimerTest {

    private final ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(1);
    private final ExecutorService virtualThreads = Executors.newVirtualThreadPerTaskExecutor();
    private final SantaseTableService games = mock(SantaseTableService.class);
    private final SantaseDealService deals = mock(SantaseDealService.class);
    private final WebSocketUtilService screens = mock(WebSocketUtilService.class);
    private final SantaseTurnTimer timers =
            new SantaseTurnTimer(new DeadlineTimer(scheduler, virtualThreads), games, deals, screens, event -> { }, new OpenStartGate());

    private final UUID gameId = UUID.randomUUID();
    private final AtomicReference<Instant> deadline = new AtomicReference<>();
    private TurnClock clock;
    private SantaseGame game;

    @BeforeEach
    void setUp() {
        clock = mock(TurnClock.class);
        when(clock.getNextMoveTime()).thenAnswer(_ -> deadline.get());
        when(clock.turnSeconds()).thenReturn(SantaseGameState.TURN_SECONDS);

        game = mock(SantaseGame.class);
        when(game.getId()).thenReturn(gameId);
        when(game.getTurnClock()).thenReturn(clock);
        // A deal under way: its deck was cut long ago.
        when(game.getState()).thenReturn(SantaseGameState.builder().build());
        when(games.findGameById(gameId)).thenReturn(Optional.of(game));
    }

    @AfterEach
    void tearDown() {
        scheduler.shutdownNow();
        virtualThreads.shutdownNow();
    }

    @Test
    @DisplayName("a timeout reported twice at once, then Continue: nobody is surrendered at the old deadline")
    void continueOutlivesADoubleReport() throws Exception {
        deadline.set(Instant.now().plusMillis(300));

        // The two reports, re-arming the same game at the same moment.
        CountDownLatch start = new CountDownLatch(1);
        Thread first = Thread.ofVirtual().start(() -> armWhen(start));
        Thread second = Thread.ofVirtual().start(() -> armWhen(start));
        start.countDown();
        first.join();
        second.join();

        // Continue: a fresh deadline, saved, and the timer set to it.
        deadline.set(Instant.now().plusSeconds(30));
        timers.update(game);

        verify(deals, after(800).never()).surrenderByInactivity(gameId);
    }

    @Test
    @DisplayName("a turn that has run out is still surrendered")
    void aTurnThatRanOutIsSurrendered() {
        deadline.set(Instant.now().minusSeconds(1));

        timers.update(game);

        verify(deals, timeout(2000)).surrenderByInactivity(gameId);
    }

    @Test
    @DisplayName("a cut not made in time is made for the cutter, and nobody is surrendered")
    void aCutThatRanOutIsMadeForThem() {
        SantaseGameState waiting = SantaseGameState.builder().cutAt(null).build();
        when(game.getState()).thenReturn(waiting);
        when(deals.cutForAbsent(gameId)).thenAnswer(_ -> {
            waiting.setCutAt(9);
            deadline.set(Instant.now().plusSeconds(SantaseGameState.TURN_SECONDS));
            return game;
        });
        deadline.set(Instant.now().minusSeconds(1));

        timers.update(game);

        verify(deals, timeout(2000)).cutForAbsent(gameId);
        verify(deals, after(300).never()).surrenderByInactivity(gameId);
    }

    @Test
    @DisplayName("after a restart, a turn that ran out while the server was down is given a fresh one, not lost")
    void downtimeIsNotThePlayersFault() {
        deadline.set(Instant.now().minusSeconds(5));
        doAnswer(_ -> {
            deadline.set(Instant.now().plusSeconds(SantaseGameState.TURN_SECONDS));
            return null;
        }).when(clock).extendNextMoveTime();
        when(games.findAllActiveGames()).thenReturn(List.of(game));

        timers.rescheduleActiveGames();

        verify(clock).extendNextMoveTime();
        verify(games).saveGame(game);
        verify(screens).updateGameState(game);
        verify(deals, after(500).never()).surrenderByInactivity(gameId);
    }

    private void armWhen(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        timers.update(game);
    }
}
