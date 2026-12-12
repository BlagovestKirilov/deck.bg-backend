package bg.deck.common.exception;

import bg.deck.common.constant.ExceptionConstants;

/**
 * Thrown when a game would start while new games are stopped for a deploy.
 *
 * <p>Answered with 503 and a sentence the player can read: unlike a game that
 * is not on offer, this one is coming back in a few minutes, and saying so is
 * the point.
 */
public class MaintenanceException extends RuntimeException {

    public MaintenanceException() {
        super(ExceptionConstants.NEW_GAMES_STOPPED);
    }

    /** With the sentence for what was refused: a sign-in is not a game. */
    public MaintenanceException(String message) {
        super(message);
    }
}
