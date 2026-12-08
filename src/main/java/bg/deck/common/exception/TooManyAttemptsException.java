package bg.deck.common.exception;

/** An account that has been given too many wrong passwords, and takes no sign-in for a while. */
public class TooManyAttemptsException extends RuntimeException {
    public TooManyAttemptsException(String username) {
        super("Too many failed sign-ins for username " + username + ".");
    }
}
