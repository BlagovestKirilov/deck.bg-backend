package bg.deck.belot.service;

import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.service.GameRecordProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Belot's record, asked for by whatever shows a player's record at every game
 * — a friend's ranks among them. The profile page still reads belot from
 * {@code GET /belot/profile}, and picks only santase and tabla out of the
 * records it is sent, so this adds nothing to it.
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
