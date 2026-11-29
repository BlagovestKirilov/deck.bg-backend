package bg.deck.common.model.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A table of four being gathered: who gathers it, the three seats around them,
 * and when it gives up waiting. Open until every seat says yes — and the game
 * starts — or it is cancelled or runs out.
 */
public record TableInviteView(
        UUID id,
        String game,
        String host,
        List<TableSeatView> seats,
        Instant expiresAt
) {
}
