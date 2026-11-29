package bg.deck.common.model.request;

import bg.deck.common.enums.TableRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Give a seat that has not been taken to another friend. */
public record TableSeatRequest(
        @NotNull TableRole role,
        @NotBlank @Size(max = 64) String username
) {
}
