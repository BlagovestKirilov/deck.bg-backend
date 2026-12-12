package bg.deck.common.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * The language an account reads the site in. Bulgarian unless the person
 * picked another; the client keeps its words in one file per language, and the
 * server its email texts in {@code i18n/messages*.properties}.
 *
 * <p>Stored by name ({@code BG}), sent as the lower-case code ({@code "bg"}) —
 * the code is what {@code <html lang>}, the client's files and a
 * {@link Locale} all use.
 */
public enum Language {

    BG("bg"),
    EN("en");

    private final String code;

    Language(String code) {
        this.code = code;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public Locale locale() {
        return Locale.forLanguageTag(code);
    }

    /** "bg" or "en", in any case; anything else is refused, and the request with it. */
    @JsonCreator
    public static Language of(String code) {
        for (Language language : values()) {
            if (language.code.equalsIgnoreCase(code)) {
                return language;
            }
        }
        throw new IllegalArgumentException("Unknown language: " + code);
    }
}
