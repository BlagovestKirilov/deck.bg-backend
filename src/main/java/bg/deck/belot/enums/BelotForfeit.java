package bg.deck.belot.enums;

/** How a game ended before its last hand: given up, left to run out, or never begun. */
public enum BelotForfeit {
    /** A player pressed "give up". */
    SURRENDER,
    /** A player let their time run out three times. */
    INACTIVITY,
    /** A player never came to the table: the game ended before it began. */
    NO_SHOW
}
