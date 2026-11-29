package bg.deck.common.model.response;

import bg.deck.common.enums.TableRole;
import bg.deck.common.enums.TableSeatStatus;

/** One seat at a table being gathered, the friend asked to it, and their answer. */
public record TableSeatView(
        TableRole role,
        String username,
        TableSeatStatus status
) {
}
