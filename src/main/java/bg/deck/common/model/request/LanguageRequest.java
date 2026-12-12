package bg.deck.common.model.request;

import bg.deck.common.constant.ValidationConstants;
import bg.deck.common.enums.Language;
import jakarta.validation.constraints.NotNull;

/**
 * The language picked on screen: "bg" or "en". Any other code is refused
 * while the body is read ({@link Language#of}), a 400.
 */
public record LanguageRequest(
        @NotNull(message = ValidationConstants.LANGUAGE_INVALID)
        Language language
) {
}
