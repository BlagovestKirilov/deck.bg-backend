package bg.deck.santase.model.event;

import bg.deck.santase.model.Card;

import java.util.UUID;

/**
 * A card both players have now seen.
 *
 * <p>Either played to the table - then it is out of play - or shown from a
 * hand and kept there: the trump card taken for the nine, or the partner of
 * a 20 or 40 announced. That is all a player at the table learns of the other
 * one's cards, and the computer counts from these and nothing else.
 *
 * @param gameId     the game
 * @param dealNumber the deal it was shown in: memory of one deal is no use in the next
 * @param holder     whose hand it stays in, or null when it was played
 * @param card       the card
 */
public record SantaseCardShown(UUID gameId, int dealNumber, String holder, Card card) {
}
