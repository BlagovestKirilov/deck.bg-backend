package bg.deck.common.exception;

import bg.deck.common.constant.ExceptionConstants;

/**
 * A guest asked for what only an account gets: a game against people, or one
 * that counts for a rank. Answered 403 - a guest plays the computer only.
 */
public class GuestNotAllowedException extends RuntimeException {

    public GuestNotAllowedException() {
        super(ExceptionConstants.GUEST_NOT_ALLOWED);
    }
}
