package bg.deck.santase.bot;

/** The things the computer can do on its turn, one at a time. */
enum SantaseBotActionKind {
    /** Take the trump card for the nine of trumps. */
    EXCHANGE,
    /** Close the deck. */
    CLOSE,
    /** Announce a 20 or 40 with one of its cards. */
    ANNOUNCE,
    /** Say 66 and end the deal. */
    DECLARE,
    /** Play a card. */
    PLAY
}
