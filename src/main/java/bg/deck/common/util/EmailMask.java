package bg.deck.common.util;

/**
 * An email address as it may be written to a log: enough to tell two apart
 * while reading one, not enough to write to. {@code b***@deck.bg}.
 */
public final class EmailMask {

    private EmailMask() {
    }

    public static String of(String email) {
        if (email == null || email.isBlank()) {
            return "none";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
