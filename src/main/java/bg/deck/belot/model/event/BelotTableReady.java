package bg.deck.belot.model.event;

import java.util.UUID;

/**
 * Everyone at a new table is there: its first clock may start.
 *
 * <p>Published when the start gate lets the table go, which happens outside
 * any transaction; {@code BelotTurnTimer} hears it and starts the table
 * through {@code BelotService}, inside one.
 *
 * @param tableId the table
 */
public record BelotTableReady(UUID tableId) {
}
