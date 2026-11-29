package bg.deck.tabla.model.event;

import java.util.UUID;

/**
 * A табла game's turn moved on: a game began, a die of the opening was
 * thrown, the dice were rolled, a turn was handed over, or the clock was set
 * again after a restart.
 *
 * <p>Published by the turn timer, which every one of those passes through, so
 * whoever plays a seat without a screen - the computer - hears when it may be
 * its turn to act.
 *
 * @param gameId the game whose turn moved
 */
public record TablaTurnMoved(UUID gameId) {
}
