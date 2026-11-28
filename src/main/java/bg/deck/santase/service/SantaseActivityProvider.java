package bg.deck.santase.service;

import bg.deck.common.constant.Constants;
import bg.deck.common.service.GameActivityProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Santase's numbers for the dashboard. */
@RequiredArgsConstructor
@Component
public class SantaseActivityProvider implements GameActivityProvider {

    private final SantaseService santaseService;
    private final SantaseTableService santaseTableService;

    @Override
    public String code() {
        return SantaseService.SANTASE;
    }

    @Override
    public long searching() {
        return santaseService.searchingCount();
    }

    @Override
    public long inProgress() {
        // Old games nobody finished are not being played.
        return santaseTableService.countInProgress(Instant.now().minus(Constants.GAME_ABANDONED_AFTER));
    }

    @Override
    public long startedSince(Instant since, boolean friendly) {
        return santaseTableService.countStartedSince(since, friendly);
    }

    @Override
    public long finishedSince(Instant since) {
        return santaseTableService.countFinishedSince(since);
    }
}
