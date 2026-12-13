package bg.deck.common.exception;

import bg.deck.common.constant.ExceptionConstants;

/**
 * As many guest games are going as the server allows at once. Answered 429:
 * the guest may try again in a moment, or register - an account is never
 * held back by it.
 */
public class GuestsFullException extends RuntimeException {

    public GuestsFullException() {
        super(ExceptionConstants.GUESTS_FULL);
    }
}
