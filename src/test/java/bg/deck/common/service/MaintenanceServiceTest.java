package bg.deck.common.service;

import bg.deck.common.repository.MaintenanceStopRepository;
import bg.deck.common.dashboard.GameActivityProvider;
import bg.deck.common.exception.MaintenanceException;
import bg.deck.common.model.MaintenanceStop;
import bg.deck.common.model.dto.MaintenanceGameCount;
import bg.deck.common.model.response.MaintenanceStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("Stopping new games before a deploy")
class MaintenanceServiceTest {

    private final MaintenanceStopRepository stops = mock(MaintenanceStopRepository.class);
    private final MaintenanceGate gate = new MaintenanceGate(stops);
    private final MaintenanceService maintenance = new MaintenanceService(gate, List.of(
            game("TABLA", 2, 1),
            game("BELOT", 1, 4),
            game("SANTASE", 3, 0)));

    @Test
    @DisplayName("new games start until an admin stops them, and again once they are let start")
    void stoppingAndStartingAgain() {
        assertDoesNotThrow(gate::requireOpen);

        MaintenanceStatus stopped = maintenance.setStopped("admin", true);
        assertThat(stopped.stopped()).isTrue();
        assertThat(stopped.since()).isNotNull();
        assertThrows(MaintenanceException.class, gate::requireOpen);

        MaintenanceStatus open = maintenance.setStopped("admin", false);
        assertThat(open.stopped()).isFalse();
        assertThat(open.since()).isNull();
        assertDoesNotThrow(gate::requireOpen);
    }

    @Test
    @DisplayName("a closing is kept in the database, and outlives the restart it was made for")
    void aStopOutlivesARestart() {
        maintenance.setStopped("admin", true);
        verify(stops).save(any(MaintenanceStop.class));

        // The server comes back up: a new gate reads the closing in force.
        MaintenanceStop closing = new MaintenanceStop("admin");
        when(stops.findFirstByActiveTrueOrderByCreatedAtAsc()).thenReturn(Optional.of(closing));
        MaintenanceGate afterRestart = new MaintenanceGate(stops);
        assertThrows(MaintenanceException.class, afterRestart::requireOpen);
    }

    @Test
    @DisplayName("opening keeps the closing on record, with who opened it and when")
    void openingKeepsTheRecord() {
        MaintenanceStop closing = new MaintenanceStop("admin");
        when(stops.findByActiveTrue()).thenReturn(List.of(closing));

        maintenance.setStopped("boss", false);

        verify(stops).saveAll(List.of(closing));
        assertThat(closing.isActive()).isFalse();
        assertThat(closing.getStoppedBy()).isEqualTo("admin");
        assertThat(closing.getOpenedBy()).isEqualTo("boss");
        assertThat(closing.getOpenedAt()).isNotNull();
        assertDoesNotThrow(gate::requireOpen);
    }

    @Test
    @DisplayName("opening writes down how long the site was closed, in seconds")
    void openingCountsTheSeconds() {
        MaintenanceStop closing = new MaintenanceStop("admin");
        Instant closedAt = Instant.parse("2026-12-12T20:00:00Z");
        ReflectionTestUtils.setField(closing, "createdAt", closedAt);

        closing.end("boss", closedAt.plusSeconds(1234));

        assertThat(closing.getClosedSeconds()).isEqualTo(1234L);
    }

    @Test
    @DisplayName("stopping twice keeps the moment of the first")
    void stoppingTwiceKeepsTheFirstMoment() {
        Instant first = maintenance.setStopped("admin", true).since();
        assertThat(maintenance.setStopped("admin", true).since()).isEqualTo(first);
    }

    @Test
    @DisplayName("the games still being played are counted per game and together")
    void countsWhatIsStillGoingOn() {
        MaintenanceStatus status = maintenance.status();

        assertThat(status.playing()).isEqualTo(6);
        assertThat(status.searching()).isEqualTo(5);
        assertThat(status.games()).containsExactly(
                new MaintenanceGameCount("BELOT", 1, 4),
                new MaintenanceGameCount("SANTASE", 3, 0),
                new MaintenanceGameCount("TABLA", 2, 1));
    }

    private static GameActivityProvider game(String code, long playing, long searching) {
        return new GameActivityProvider() {
            @Override public String code() { return code; }
            @Override public long searching() { return searching; }
            @Override public long inProgress() { return playing; }
            @Override public long startedSince(Instant since, boolean friendly) { return 0; }
            @Override public long finishedSince(Instant since) { return 0; }
        };
    }
}
