package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Bidding;
import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.Deck;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.enums.BidKind;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a computer sees of a deal when it is its turn - no more than a person
 * in that seat who remembers every card played: its own cards, what was said
 * in the bidding, and the tricks on the table. Never another seat's hand.
 *
 * @param seat     where it sits
 * @param hand     its cards now: five while the bidding is on
 * @param legal    the cards the rules let it play now; empty in the bidding
 * @param dealer   who dealt
 * @param bidding  where the bidding stands
 * @param bids     everything said in it, in order
 * @param contract what is being played, or null while the bidding is on
 * @param tricks   every trick so far, the last possibly unfinished
 * @param said     what has been announced out loud in this hand, as the table heard it
 */
record BelotBotView(
        Seat seat,
        List<Card> hand,
        List<Card> legal,
        Seat dealer,
        Bidding bidding,
        List<BidAction> bids,
        Contract contract,
        List<Trick> tricks,
        List<BelotBotSaid> said
) {

    /** The seat that leads the first trick, and speaks first: the one after the dealer. */
    Seat first() {
        return dealer.next();
    }

    /** Whether its own pair plays first in this deal. */
    boolean myPairIsFirst() {
        return first() == seat || first() == seat.partner();
    }

    /** The trick being played, empty when it leads. */
    Trick current() {
        if (tricks.isEmpty()) {
            return Trick.empty();
        }
        Trick last = tricks.getLast();
        return last.plays().size() < Seat.values().length ? last : Trick.empty();
    }

    /** The suit, if any, this seat named in the bidding: the last one it bid. */
    Optional<Suit> suitNamedBy(Seat who) {
        Suit named = null;
        for (BidAction bid : bids) {
            if (bid.seat() == who && bid.kind() == BidKind.BID && bid.contract().trumpSuit().isPresent()) {
                named = bid.contract().trumpSuit().get();
            }
        }
        return Optional.ofNullable(named);
    }

    /** Every card played so far, by anyone. */
    List<Card> played() {
        List<Card> cards = new ArrayList<>();
        for (Trick trick : tricks) {
            for (Play play : trick.plays()) {
                cards.add(play.card());
            }
        }
        return cards;
    }

    /** The cards this seat has played so far. */
    List<Card> playedBy(Seat who) {
        List<Card> cards = new ArrayList<>();
        for (Trick trick : tricks) {
            for (Play play : trick.plays()) {
                if (play.seat() == who) {
                    cards.add(play.card());
                }
            }
        }
        return cards;
    }

    /** The cards it has not seen: in the other three hands. */
    List<Card> unseen() {
        List<Card> cards = new ArrayList<>(Deck.full());
        cards.removeAll(hand);
        cards.removeAll(played());
        return cards;
    }

    /**
     * The suits each seat has shown it has none of: it did not follow when
     * that suit was led. "What I throw, I have not" - the one sure thing a
     * card says about a hand.
     */
    Map<Seat, Set<Suit>> voids() {
        Map<Seat, Set<Suit>> voids = new EnumMap<>(Seat.class);
        for (Seat each : Seat.values()) {
            voids.put(each, EnumSet.noneOf(Suit.class));
        }
        for (Trick trick : tricks) {
            Optional<Suit> led = trick.ledSuit();
            for (Play play : trick.plays()) {
                if (led.isPresent() && play.card().suit() != led.get()) {
                    voids.get(play.seat()).add(led.get());
                }
            }
        }
        return voids;
    }
}
