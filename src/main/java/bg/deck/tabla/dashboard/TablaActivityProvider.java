package bg.deck.tabla.dashboard;

import bg.deck.common.dashboard.DashboardConstants;
import bg.deck.common.dashboard.GameActivityProvider;
import bg.deck.tabla.service.TablaService;
import bg.deck.tabla.service.TablaUtilService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Tabla's numbers for the dashboard. */
@RequiredArgsConstructor
@Component
public class TablaActivityProvider implements GameActivityProvider {

    private final TablaService tablaService;
    private final TablaUtilService tablaUtilService;

    @Override
    public String code() {
        return TablaService.TABLA;
    }

    @Override
    public long searching() {
        return tablaService.searchingCount();
    }

    @Override
    public long inProgress() {
        // Old games nobody finished are not being played.
        return tablaUtilService.countInProgress(Instant.now().minus(DashboardConstants.GAME_ABANDONED_AFTER));
    }

    @Override
    public long startedSince(Instant since, boolean friendly) {
        return tablaUtilService.countStartedSince(since, friendly);
    }

    @Override
    public long finishedSince(Instant since) {
        return tablaUtilService.countFinishedSince(since);
    }
}
