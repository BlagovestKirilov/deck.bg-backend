package bg.deck.belot.bot;

import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.CardPoints;
import bg.deck.belot.engine.LegalMoves;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.engine.TrickResolver;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The last three tricks played out, every way they can go.
 *
 * <p>The computer does not know where the unseen cards lie, only which they
 * are, how many each seat holds, which suits a seat has shown it is out of,
 * and what each has announced. So it deals them out in ways that fit all that, plays each to the end
 * with both pairs at their best - the rules of following, raising and
 * trumping applied as the table applies them - and takes the card that does
 * best over them all, the last trick's ten included.
 */
final class BelotBotEndgame {

    /** With this many cards or fewer in its hand, the rest is searched. */
    static final int CARDS = 3;
    /** How many ways of dealing the unseen cards are played out for one card. */
    private static final int DEALS = 40;

    private final Contract contract;
    private final Seat me;

    private BelotBotEndgame(Contract contract, Seat me) {
        this.contract = contract;
        this.me = me;
    }

    static Card best(BelotBotView view) {
        List<Card> legal = view.legal();
        BelotBotEndgame search = new BelotBotEndgame(view.contract(), view.seat());
        // The same position is always dealt the same ways: a table reloaded is played alike.
        Random random = new Random(31L * view.unseen().hashCode() + view.hand().hashCode());
        Map<Seat, Integer> left = cardsLeft(view);
        Map<Seat, Set<Suit>> voids = view.voids();

        Map<Seat, Set<Card>> held = BelotBotReading.held(view);

        long[] totals = new long[legal.size()];
        int dealt = 0;
        // First only the ways that fit everything announced; if it finds
        // none in its tries, the ways that fit the cards it is sure of.
        for (boolean announced : new boolean[]{true, false}) {
            for (int attempt = 0; attempt < DEALS * 25 && dealt < DEALS; attempt++) {
                Map<Seat, List<Card>> hands = deal(view, left, voids, held, announced, random);
                if (hands == null) {
                    continue;
                }
                dealt++;
                for (int i = 0; i < legal.size(); i++) {
                    totals[i] += search.after(hands, view.current(), view.seat(), legal.get(i));
                }
            }
            if (dealt > 0) {
                break;
            }
        }
        // Nothing it could deal fits what it has seen: fall back on the rules.
        if (dealt == 0) {
            return BelotBotPlay.byRule(view);
        }
        int best = 0;
        for (int i = 1; i < legal.size(); i++) {
            if (totals[i] > totals[best] || totals[i] == totals[best]
                    && CardPoints.of(legal.get(i), view.contract()) < CardPoints.of(legal.get(best), view.contract())) {
                best = i;
            }
        }
        return legal.get(best);
    }

    /** How many cards each other seat still holds: eight, less what it has played. */
    private static Map<Seat, Integer> cardsLeft(BelotBotView view) {
        Map<Seat, Integer> left = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            left.put(seat, 8);
        }
        for (Trick trick : view.tricks()) {
            for (Play play : trick.plays()) {
                left.merge(play.seat(), -1, Integer::sum);
            }
        }
        return left;
    }

    /**
     * One way the unseen cards may lie: each given to a seat that still has
     * room and has not shown it is out of that suit, the cards it knows a
     * seat to hold given to that seat first. Null when the cards, in this
     * order, cannot be placed - or, with {@code announced}, when a seat could
     * not have announced what it did with the cards this gives it.
     */
    private static Map<Seat, List<Card>> deal(BelotBotView view, Map<Seat, Integer> left,
                                               Map<Seat, Set<Suit>> voids, Map<Seat, Set<Card>> held,
                                               boolean announced, Random random) {
        List<Card> cards = new ArrayList<>(view.unseen());
        Collections.shuffle(cards, random);
        Map<Seat, List<Card>> hands = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            hands.put(seat, new ArrayList<>());
        }
        hands.get(view.seat()).addAll(view.hand());
        List<Seat> others = new ArrayList<>();
        for (Seat seat : Seat.values()) {
            if (seat != view.seat()) {
                others.add(seat);
            }
        }
        for (Seat seat : others) {
            hands.get(seat).addAll(held.get(seat));
            cards.removeAll(held.get(seat));
            if (hands.get(seat).size() > left.get(seat)) {
                return null;
            }
        }
        for (Card card : cards) {
            List<Seat> may = others.stream()
                    .filter(seat -> hands.get(seat).size() < left.get(seat) && !voids.get(seat).contains(card.suit()))
                    .toList();
            if (may.isEmpty()) {
                return null;
            }
            hands.get(may.get(random.nextInt(may.size()))).add(card);
        }
        if (announced && others.stream().anyMatch(seat -> !BelotBotReading.fits(view, seat, hands.get(seat)))) {
            return null;
        }
        return hands;
    }

    /** What the rest of the deal is worth to its pair after this card, with these hands. */
    private int after(Map<Seat, List<Card>> hands, Trick trick, Seat seat, Card card) {
        hands.get(seat).remove(card);
        int value = played(hands, trick.with(new Play(seat, card)), seat);
        hands.get(seat).add(card);
        return value;
    }

    private int played(Map<Seat, List<Card>> hands, Trick trick, Seat by) {
        if (trick.plays().size() < Seat.values().length) {
            return best(hands, trick, by.next());
        }
        Seat winner = TrickResolver.winning(trick, contract).orElseThrow().seat();
        int points = trick.plays().stream().mapToInt(play -> CardPoints.of(play.card(), contract)).sum();
        boolean over = hands.values().stream().allMatch(List::isEmpty);
        if (over) {
            points += CardPoints.lastTrick(contract);
        }
        int signed = winner == me || winner.isPartnerOf(me) ? points : -points;
        return over ? signed : signed + best(hands, Trick.empty(), winner);
    }

    /** The best this seat can do from here: its own pair's most, the other pair's least. */
    private int best(Map<Seat, List<Card>> hands, Trick trick, Seat seat) {
        boolean ours = seat == me || seat.isPartnerOf(me);
        List<Card> legal = List.copyOf(LegalMoves.of(hands.get(seat), trick, seat, contract));
        int best = ours ? Integer.MIN_VALUE : Integer.MAX_VALUE;
        for (Card card : legal) {
            int value = after(hands, trick, seat, card);
            best = ours ? Math.max(best, value) : Math.min(best, value);
        }
        return best;
    }
}
