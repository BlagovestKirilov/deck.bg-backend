package bg.deck.common.model.response;

import bg.deck.common.enums.Language;
import com.fasterxml.jackson.annotation.JsonProperty;

/** What the settings page shows: the account, its address and its language. */
public record SettingsResponse(
        String username,
        String email,
        @JsonProperty("isEmailConfirmed")
        boolean emailConfirmed,
        Language language
) {
}
