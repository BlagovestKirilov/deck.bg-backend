package bg.deck.common.service;

import bg.deck.common.dashboard.GameActivityProvider;
import bg.deck.common.model.dto.MaintenanceGameCount;
import bg.deck.common.model.response.MaintenanceStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * Getting the server ready for a deploy: stopping new games and counting the
 * ones still being played, so the restart waits for them.
 *
 * <p>Read by the admin page and by the deploy itself, through the management
 * port ({@code /actuator/maintenance}), which only the server can reach.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class MaintenanceService {

    private final MaintenanceGate gate;
    private final List<GameActivityProvider> games;

    /** Whether new games are stopped, and what is still going on. */
    public MaintenanceStatus status() {
        List<MaintenanceGameCount> counts = games.stream()
                .sorted(Comparator.comparing(GameActivityProvider::code))
                .map(game -> new MaintenanceGameCount(game.code(), game.inProgress(), game.searching()))
                .toList();
        return new MaintenanceStatus(
                gate.isClosed(),
                gate.closedAt().orElse(null),
                counts.stream().mapToLong(MaintenanceGameCount::playing).sum(),
                counts.stream().mapToLong(MaintenanceGameCount::searching).sum(),
                counts);
    }

    /** Stops new games, or lets them start again. */
    public MaintenanceStatus setStopped(String admin, boolean stopped) {
        boolean before = gate.isClosed();
        if (stopped) {
            gate.close(admin);
        } else {
            gate.open(admin);
        }
        log.info("Admin {} set new games stopped: {} -> {}", admin, before, stopped);
        return status();
    }
}
