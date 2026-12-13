package bg.deck.belot.service;

import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.service.GameRecordProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Belot's record, asked for by whatever shows a player's record at every game
 * — a friend's ranks and the statistics page ({@code GET /user/stats}) among
 * them. {@code GET /belot/profile} and {@code /user/profile} are kept for the
 * clients that read belot from there.
 */
@RequiredArgsConstructor
@Component
public class BelotRecordProvider implements GameRecordProvider {

    private final BelotStatsService belotStatsService;

    @Override
    public String code() {
        return BelotService.BELOT;
    }

    @Override
    public GameStatsDTO recordOf(String username) {
        return belotStatsService.view(username);
    }
}
