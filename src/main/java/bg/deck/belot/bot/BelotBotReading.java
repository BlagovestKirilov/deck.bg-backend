package bg.deck.belot.bot;

import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.engine.TrickResolver;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What the computer reads from what the table has heard and seen - as a
 * player who listens does, and from nothing else.
 *
 * <p>From what was announced: a belote said with the king leaves the queen in
 * that hand; a sequence or a carré is some cards of that seat's eight, and
 * when the cards it has seen leave only one place for them - or the same
 * cards in every place - it knows where they are.
 *
 * <p>From what a partner throws on a trick that is its side's: a jack (an
 * ace where the suit is not a trump) asks for that suit; any other card says
 * "what I throw, I have not" - there is nothing for it there.
 */
final class BelotBotReading {

    /** The ranks a carré is announced of: sevens and eights are worth nothing. */
    private static final List<Rank> CARRE_RANKS =
            List.of(Rank.JACK, Rank.NINE, Rank.ACE, Rank.TEN, Rank.KING, Rank.QUEEN);

    private BelotBotReading() {
    }

    /**
     * The cards it knows to be in each other seat's hand now, from what that
     * seat announced: those that are in every way the announcement can still
     * be made up.
     */
    static Map<Seat, Set<Card>> held(BelotBotView view) {
        Map<Seat, Set<Card>> held = new EnumMap<>(Seat.class);
        for (Seat seat : Seat.values()) {
            held.put(seat, new HashSet<>());
        }
        if (view.said().isEmpty()) {
            return held;
        }
        List<Card> unseen = view.unseen();
        Map<Seat, Set<Suit>> voids = view.voids();
        for (BelotBotSaid said : view.said()) {
            Seat who = said.seat();
            if (who == view.seat()) {
                continue;
            }
            List<Card> playedByThem = view.playedBy(who);
            Set<Card> common = null;
            for (List<Card> cards : waysToHold(said)) {
                boolean possible = cards.stream().allMatch(card -> playedByThem.contains(card)
                        || unseen.contains(card) && !voids.get(who).contains(card.suit()));
                if (!possible) {
                    continue;
                }
                Set<Card> stillHeld = new HashSet<>(cards);
                stillHeld.retainAll(unseen);
                if (common == null) {
                    common = stillHeld;
                } else {
                    common.retainAll(stillHeld);
                }
            }
            if (common != null) {
                held.get(who).addAll(common);
            }
        }
        return held;
    }

    /** Whether this seat, with these cards left, can have announced all it did. */
    static boolean fits(BelotBotView view, Seat who, List<Card> left) {
        Set<Card> dealt = new HashSet<>(left);
        dealt.addAll(view.playedBy(who));
        for (BelotBotSaid said : view.said()) {
            if (said.seat() == who && waysToHold(said).stream().noneMatch(dealt::containsAll)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The suit this seat has asked for and not yet been given: it threw the
     * top card of it - the jack of a trump, the ace otherwise - on a trick
     * its own side was taking, and the suit has not been led since.
     */
    static Optional<Suit> askedFor(BelotBotView view, Seat who) {
        Contract contract = view.contract();
        Suit asked = null;
        for (Trick trick : view.tricks()) {
            Optional<Suit> led = trick.ledSuit();
            if (led.isEmpty()) {
                continue;
            }
            if (led.get() == asked) {
                asked = null;
            }
            for (Play play : discardsOnOwnTrick(trick, who, contract)) {
                if (play.card().rank() == top(contract, play.card().suit())) {
                    asked = play.card().suit();
                }
            }
        }
        return Optional.ofNullable(asked);
    }

    /** The suits this seat has thrown a card of that asks for nothing: it wants none of them. */
    static Set<Suit> thrownAway(BelotBotView view, Seat who) {
        Contract contract = view.contract();
        Set<Suit> thrown = EnumSet.noneOf(Suit.class);
        for (Trick trick : view.tricks()) {
            for (Play play : discardsOnOwnTrick(trick, who, contract)) {
                if (play.card().rank() != top(contract, play.card().suit())) {
                    thrown.add(play.card().suit());
                }
            }
        }
        askedFor(view, who).ifPresent(thrown::remove);
        return thrown;
    }

    /**
     * What this seat threw onto a trick its side was taking: a card of
     * another suit than the one led, and not a trump put on a plain suit.
     */
    private static List<Play> discardsOnOwnTrick(Trick trick, Seat who, Contract contract) {
        Optional<Suit> led = trick.ledSuit();
        List<Play> discards = new ArrayList<>();
        if (led.isEmpty()) {
            return discards;
        }
        Seat taking = TrickResolver.winning(trick, contract).orElseThrow().seat();
        if (taking != who && !taking.isPartnerOf(who)) {
            return discards;
        }
        for (Play play : trick.plays()) {
            Suit suit = play.card().suit();
            boolean ruff = contract.trumpSuit().map(trump -> trump == suit).orElse(false);
            if (play.seat() == who && suit != led.get() && !ruff) {
                discards.add(play);
            }
        }
        return discards;
    }

    /** The card that takes a suit as this contract ranks it: the jack of a trump, the ace otherwise. */
    static Rank top(Contract contract, Suit suit) {
        return contract.isTrump(suit) ? Rank.JACK : Rank.ACE;
    }

    /** Every set of cards that would make up what was said. */
    private static List<List<Card>> waysToHold(BelotBotSaid said) {
        List<List<Card>> ways = new ArrayList<>();
        Rank[] ranks = Rank.values();
        // Declared seven to ace: the natural order, which sequences run in.
        switch (said.kind()) {
            case BELOTE -> ways.add(List.of(new Card(said.suit(), Rank.KING), new Card(said.suit(), Rank.QUEEN)));
            case CARRE -> {
                for (Rank rank : CARRE_RANKS) {
                    List<Card> four = new ArrayList<>();
                    for (Suit suit : Suit.values()) {
                        four.add(new Card(suit, rank));
                    }
                    ways.add(four);
                }
            }
            case TERZ, QUARTE, QUINTE -> {
                int length = said.kind() == DeclarationKind.TERZ ? 3 : said.kind() == DeclarationKind.QUARTE ? 4 : 5;
                for (Suit suit : Suit.values()) {
                    for (int from = 0; from + length <= ranks.length; from++) {
                        List<Card> run = new ArrayList<>();
                        for (int i = from; i < from + length; i++) {
                            run.add(new Card(suit, ranks[i]));
                        }
                        ways.add(run);
                    }
                }
            }
        }
        return ways;
    }
}
