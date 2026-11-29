package bg.deck.santase.model.event;

import java.util.UUID;

/**
 * A сантасе game's turn moved on: a game or a deal began, a card was played,
 * a 20 or 40 announced, the deck closed, the nine exchanged, or the clock was
 * set again after a restart.
 *
 * <p>Published by the turn timer, which every one of those passes through, so
 * whoever plays a seat without a screen - the computer - hears when it may be
 * its turn to act.
 *
 * @param gameId the game whose turn moved
 */
public record SantaseTurnMoved(UUID gameId) {
}
