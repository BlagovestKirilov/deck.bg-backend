package bg.deck.belot.model.event;

import java.util.Set;
import java.util.UUID;

/**
 * Someone at a new table did not come in time: the table ends before its
 * first cut.
 *
 * <p>Published by the start gate outside any transaction, as
 * {@link BelotTableReady} is; {@code BelotTurnTimer} hears it and ends the
 * table through {@code BelotService}, inside one.
 *
 * @param tableId the table
 * @param absent  who did not come
 */
public record BelotNoShow(UUID tableId, Set<String> absent) {
}
