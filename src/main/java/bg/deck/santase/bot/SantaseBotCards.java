package bg.deck.santase.bot;

import bg.deck.santase.enums.Rank;
import bg.deck.santase.enums.Suit;
import bg.deck.santase.model.Card;
import lombok.experimental.UtilityClass;

import java.util.Collection;

/**
 * The 24 cards as small numbers, and sets of them as the bits of an int, so
 * the computer can weigh thousands of ways a deal may go in a moment.
 *
 * <p>A card's number is its suit times six plus its rank, the ranks counted
 * from the nine up - so within a suit a higher number is a higher card, which
 * is the order they take tricks in.
 */
@UtilityClass
class SantaseBotCards {

    static final int NONE = -1;
    static final int ALL = (1 << 24) - 1;

    /** The ranks in {@link Rank}'s order, which is the order they take tricks in. */
    static final int NINE = 0;
    static final int JACK = 1;
    static final int QUEEN = 2;
    static final int KING = 3;
    static final int TEN = 4;
    static final int ACE = 5;

    private static final int[] POINTS = {0, 2, 3, 4, 10, 11};

    static int code(Card card) {
        return code(card.getSuit().ordinal(), card.getRank().ordinal());
    }

    static int code(int suit, int rank) {
        return suit * 6 + rank;
    }

    static int suit(int card) {
        return card / 6;
    }

    static int rank(int card) {
        return card % 6;
    }

    static int points(int card) {
        return POINTS[rank(card)];
    }

    static int bit(int card) {
        return 1 << card;
    }

    static boolean has(int set, int card) {
        return card != NONE && (set & bit(card)) != 0;
    }

    static int count(int set) {
        return Integer.bitCount(set);
    }

    /** Every card of one suit. */
    static int suitMask(int suit) {
        return 0b111111 << (suit * 6);
    }

    static int maskOf(Collection<Card> cards) {
        int set = 0;
        for (Card card : cards) {
            set |= bit(code(card));
        }
        return set;
    }

    /** The points of every card in a set. */
    static int pointsOf(int set) {
        int total = 0;
        for (int rest = set; rest != 0; rest &= rest - 1) {
            total += points(Integer.numberOfTrailingZeros(rest));
        }
        return total;
    }

    /** The other card of a king and queen of the same suit. */
    static int partner(int card) {
        return code(suit(card), rank(card) == KING ? QUEEN : KING);
    }

    static boolean isKingOrQueen(int card) {
        return rank(card) == KING || rank(card) == QUEEN;
    }

    /**
     * Whether a card played second takes the trick from the card led: a higher
     * card of the same suit, or any trump on a card that is not one.
     */
    static boolean beats(int answer, int led, int trump) {
        if (suit(answer) == suit(led)) {
            return rank(answer) > rank(led);
        }
        return suit(answer) == trump;
    }

    /** The points a seat scores for the game when its opponent ends the deal with these. */
    static int gamePoints(int loserScore, boolean loserTook) {
        if (!loserTook) {
            return 3;
        }
        return loserScore < 33 ? 2 : 1;
    }

    static Suit suitOf(int card) {
        return Suit.values()[suit(card)];
    }

    static Rank rankOf(int card) {
        return Rank.values()[rank(card)];
    }
}
