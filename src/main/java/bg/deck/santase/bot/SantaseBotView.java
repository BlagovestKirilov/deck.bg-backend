package bg.deck.santase.bot;

/**
 * What the computer sees of a deal when it is its turn - no more than a person
 * sitting there who remembers every card that has been played.
 *
 * <p>Card sets are bit sets, as {@link SantaseBotCards} counts them.
 *
 * @param hand        its cards
 * @param playable    those it may play now: all of them, or the two of a 20 or
 *                    40 just announced
 * @param unseen      the cards it has not seen and that may be in the
 *                    opponent's hand: the opponent's hand and the deck while
 *                    the deck is open, the hand and what was put aside once it
 *                    is closed. The trump card face up is seen.
 * @param opponentHandSize how many cards the opponent holds
 * @param trump       the trump suit
 * @param faceUpTrump the trump card under the deck, or none once it is gone
 * @param deckSize    cards left to draw
 * @param closed      the deck is closed, by either
 * @param closedByMe  the computer closed it
 * @param leading     it plays first to this trick
 * @param opponentLed the card the opponent led to this trick, or none
 * @param myScore     its points in this deal, its 20 and 40 included
 * @param opponentScore the opponent's
 * @param iTook       it has taken a trick this deal
 * @param opponentTook the opponent has
 * @param announced   it announced a 20 or 40 this turn, and is still to play one of its two cards
 */
record SantaseBotView(
        int hand,
        int playable,
        int unseen,
        int opponentHandSize,
        int trump,
        int faceUpTrump,
        int deckSize,
        boolean closed,
        boolean closedByMe,
        boolean leading,
        int opponentLed,
        int myScore,
        int opponentScore,
        boolean iTook,
        boolean opponentTook,
        boolean announced
) {

    /** The deal's last part: no more cards to draw, and every card must be answered by the rules. */
    boolean endgame() {
        return closed || deckSize == 0;
    }

    /** A 20 or 40 may be announced: not before the first trick of a deal. */
    boolean announceAllowed() {
        return deckSize != SantaseBotConstants.FULL_DECK;
    }

    /** The nine may be exchanged or the deck closed: leading, with more than two cards and not the untouched twelve. */
    boolean mayExchangeOrClose() {
        return leading && !closed && deckSize > 2 && deckSize != SantaseBotConstants.FULL_DECK;
    }

    /** A 20 or 40 was announced this turn: only its two cards may be played, and nothing announced again. */
    boolean announcedThisTurn() {
        return announced;
    }
}
