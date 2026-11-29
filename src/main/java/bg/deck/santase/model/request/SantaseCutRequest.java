package bg.deck.santase.model.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Where the player cutting touched the deck.
 *
 * @param at the card it is cut at, counted from the top of the spread deck of
 *           24; never the very top or bottom, which would not be a cut
 */
public record SantaseCutRequest(@NotNull @Min(1) @Max(23) Integer at) {
}
