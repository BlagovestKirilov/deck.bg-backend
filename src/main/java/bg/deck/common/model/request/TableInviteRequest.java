package bg.deck.common.model.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Gather a table: the game, and the three friends for the seats around the one asking. */
public record TableInviteRequest(
        @NotBlank @Size(max = 20) String game,
        @NotBlank @Size(max = 64) String partner,
        @NotBlank @Size(max = 64) String left,
        @NotBlank @Size(max = 64) String right
) {
}
