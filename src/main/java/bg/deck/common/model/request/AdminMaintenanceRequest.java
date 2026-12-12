package bg.deck.common.model.request;

import jakarta.validation.constraints.NotNull;

/** New games stopped ahead of a deploy, or let start again. */
public record AdminMaintenanceRequest(@NotNull Boolean stopped) {
}
