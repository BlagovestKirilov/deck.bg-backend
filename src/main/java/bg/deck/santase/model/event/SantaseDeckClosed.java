package bg.deck.santase.model.event;

import bg.deck.santase.model.Card;

import java.util.List;
import java.util.UUID;

/**
 * A deal's deck was closed, and these cards went out of play unseen.
 *
 * <p>A player who has followed the deal knows the cards it has not seen are
 * now these and the opponent's hand, though not which are which. The game
 * keeps no record of them once the deck is cleared, so the computer, which
 * plays by what such a player would know, hears them here.
 *
 * @param gameId  the game
 * @param removed the cards that were left in the deck, the trump card among them
 */
public record SantaseDeckClosed(UUID gameId, List<Card> removed) {
}
