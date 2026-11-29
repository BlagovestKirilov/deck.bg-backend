package bg.deck.santase.bot;

/**
 * The computer's next action.
 *
 * @param kind what it does
 * @param card the card it does it with, as {@link SantaseBotCards} numbers it,
 *             or none for an exchange, a close or 66
 */
record SantaseBotDecision(SantaseBotActionKind kind, int card) {

    static SantaseBotDecision of(SantaseBotActionKind kind) {
        return new SantaseBotDecision(kind, SantaseBotCards.NONE);
    }

    static SantaseBotDecision play(int card) {
        return new SantaseBotDecision(SantaseBotActionKind.PLAY, card);
    }

    static SantaseBotDecision announce(int card) {
        return new SantaseBotDecision(SantaseBotActionKind.ANNOUNCE, card);
    }
}
