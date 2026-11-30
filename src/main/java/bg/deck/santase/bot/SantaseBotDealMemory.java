package bg.deck.santase.bot;

import java.util.HashMap;
import java.util.Map;

/**
 * What the computer has seen of one deal: the cards played, and the cards each
 * player showed and still holds. Card sets as {@link SantaseBotCards} counts them.
 */
final class SantaseBotDealMemory {

    final int dealNumber;
    int played;
    final Map<String, Integer> shown = new HashMap<>();

    SantaseBotDealMemory(int dealNumber) {
        this.dealNumber = dealNumber;
    }

    void play(int card) {
        played |= SantaseBotCards.bit(card);
        shown.replaceAll((holder, cards) -> cards & ~SantaseBotCards.bit(card));
    }

    void show(String holder, int card) {
        shown.merge(holder, SantaseBotCards.bit(card), (a, b) -> a | b);
    }
}
