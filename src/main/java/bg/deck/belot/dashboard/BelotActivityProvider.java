package bg.deck.belot.dashboard;

import bg.deck.common.dashboard.GameActivityProvider;
import bg.deck.belot.service.BelotService;
import bg.deck.belot.service.BelotTableService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Belot's numbers for the dashboard. A table that plays on is not abandoned —
 * three missed turns forfeit it — so there is no idle cut-off, and there are
 * no friendly belot games yet.
 */
@RequiredArgsConstructor
@Component
public class BelotActivityProvider implements GameActivityProvider {

    private final BelotTableService belotTableService;

    @Override
    public String code() {
        return BelotService.BELOT;
    }

    @Override
    public long searching() {
        return belotTableService.countSearching();
    }

    @Override
    public long inProgress() {
        return belotTableService.countInProgress();
    }

    @Override
    public long startedSince(Instant since, boolean friendly) {
        return friendly ? 0 : belotTableService.countStartedSince(since);
    }

    @Override
    public long finishedSince(Instant since) {
        return belotTableService.countFinishedSince(since);
    }
}
