package bg.deck.belot.bot;

import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.CardPoints;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.engine.TrickResolver;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * How the computer plays its cards. It counts every card played and reads
 * from them who has none of which suit; it never sees another hand.
 *
 * <p>Leading a suit contract: its side named the trump - it draws the other
 * side's trumps, with its top trump if that takes, with a small one to knock
 * theirs out if it is long, and the declarer's partner leads trumps at once.
 * Then it takes the tricks nothing can take from it, leads the suit its
 * partner named, and otherwise leads small from its longest suit.
 *
 * <p>Leading без коз or всичко коз: a bare top card in its partner's suit is
 * led at once, so the suit is not blocked. At всичко коз it takes its own
 * tricks first, from the top, and then leads to its partner or works on a
 * long suit - three or more - with a small card. At без коз the long suit
 * comes before the aces, which stay to stop the other suits. It does not lead a bare
 * nine (ten, at без коз), nor from under one with a single card beside it.
 *
 * <p>Following: its partner taking the trick surely, it gives points - but
 * keeps its covered nine when partner draws the jack of trumps, and its own
 * sure tricks. An opponent taking it: it takes the trick as cheaply as it can
 * when it plays last or holds a card nothing beats, plays high in third seat,
 * low in second unless there are points to save. Unable to take: the least
 * it has.
 *
 * <p>Partner led to it and the trick is not yet safe: it takes with its card
 * that nothing beats, and gives the suit back when it leads. Last to play on
 * a plain suit under a trump contract, it takes with its richest card.
 *
 * <p>Between partners, by the cards alone ({@link BelotBotReading}): on a
 * trick that is surely its side's, at без коз or всичко коз, it throws the
 * top card of a suit it holds from the top down to ask for that suit, and when its partner
 * has asked so it leads that suit at once. A suit its partner threw a small
 * card of it does not lead to. What a seat has announced tells it where some
 * cards are: one its partner holds is no danger to its own.
 */
final class BelotBotPlay {

    private BelotBotPlay() {
    }

    static Card choose(BelotBotView view) {
        List<Card> legal = view.legal();
        if (legal.size() == 1) {
            return legal.getFirst();
        }
        Optional<BelotBotView> plain = withoutTrumpsToLead(view);
        if (plain.isPresent()) {
            return choose(plain.get());
        }
        // The last four tricks are played out, every way the unseen cards may lie.
        if (view.hand().size() <= BelotBotEndgame.CARDS) {
            return BelotBotEndgame.best(view);
        }
        return byRule(view);
    }

    /**
     * The same position with only its plain cards to lead, when every trump
     * left is its own: there is nobody to draw them from, and each is a trick
     * whenever it is played - the last one with the last trick's ten. The
     * search would not know: it plays as if every hand lay open, where the
     * order often comes to the same. Empty when it has no such choice.
     */
    private static Optional<BelotBotView> withoutTrumpsToLead(BelotBotView view) {
        Optional<Suit> trump = view.contract().trumpSuit();
        if (trump.isEmpty() || !view.current().isEmpty() || !of(view.unseen(), trump.get()).isEmpty()) {
            return Optional.empty();
        }
        List<Card> plain = view.legal().stream().filter(card -> card.suit() != trump.get()).toList();
        if (plain.isEmpty() || plain.size() == view.legal().size()) {
            return Optional.empty();
        }
        return Optional.of(new BelotBotView(view.seat(), view.hand(), plain, view.dealer(), view.bidding(),
                view.bids(), view.contract(), view.tricks(), view.said()));
    }

    /** The card its rules of play choose, with no search of what is left. */
    static Card byRule(BelotBotView view) {
        return view.current().isEmpty() ? lead(view) : follow(view);
    }

    /* ------------------------------------------------------------------
       Leading
       ------------------------------------------------------------------ */

    private static Card lead(BelotBotView view) {
        return view.contract().trumpSuit().isPresent() ? leadSuitContract(view) : leadNoSuit(view);
    }

    private static Card leadSuitContract(BelotBotView view) {
        Contract contract = view.contract();
        Suit trump = contract.trumpSuit().orElseThrow();
        Seat me = view.seat();
        List<Card> hand = view.legal();
        Seat declarer = view.bidding().holder().orElse(me);
        boolean ours = declarer == me || declarer.isPartnerOf(me);

        List<Card> trumps = of(hand, trump);
        // Its last trump is not drawn with: it is kept for the last trick and
        // its ten. From four cards on, the search decides when it goes.
        boolean keptForLast = trumps.size() == 1 && hand.size() > 1 && hand.size() <= 5;
        if (ours && theyMayHoldTrumps(view, trump) && !trumps.isEmpty() && !keptForLast) {
            Card top = strongest(trumps, contract);
            if (isMaster(view, top)) {
                return top;
            }
            // The declarer's partner plays a trump at the first chance; the
            // declarer, long in them, a small one to knock the big ones out.
            if (declarer != me || trumps.size() >= 3) {
                return weakest(trumps, contract);
            }
        }

        Optional<Card> sure = hand.stream()
                .filter(card -> card.suit() != trump && sureTrick(view, card))
                .max(Comparator.comparingInt(card -> CardPoints.of(card, contract)));
        if (sure.isPresent()) {
            return sure.get();
        }

        // The suit partner asked for with a thrown ace, before the one it named.
        Optional<Suit> asked = BelotBotReading.askedFor(view, me.partner()).filter(suit -> suit != trump);
        if (asked.isPresent() && !of(hand, asked.get()).isEmpty()) {
            return toPartner(view, of(hand, asked.get()));
        }
        Optional<Suit> partners = view.suitNamedBy(me.partner()).or(() -> ledByPartner(view))
                .filter(suit -> suit != trump);
        if (partners.isPresent() && !of(hand, partners.get()).isEmpty()) {
            return weakest(of(hand, partners.get()), contract);
        }

        return smallFromLongest(view, hand, trump);
    }

    private static Card leadNoSuit(BelotBotView view) {
        Contract contract = view.contract();
        Seat me = view.seat();
        List<Card> hand = view.legal();
        List<Card> masters = hand.stream().filter(card -> isMaster(view, card)).toList();
        Optional<Suit> partners = view.suitNamedBy(me.partner()).or(() -> ledByPartner(view));

        // Partner threw a jack (an ace, at без коз): that suit, at once.
        Optional<Suit> asked = BelotBotReading.askedFor(view, me.partner());
        if (asked.isPresent() && !of(hand, asked.get()).isEmpty()) {
            return toPartner(view, of(hand, asked.get()));
        }
        // A bare top card in partner's suit blocks it: out with it first.
        if (partners.isPresent()) {
            List<Card> inPartners = of(hand, partners.get());
            if (inPartners.size() == 1 && isMaster(view, inPartners.getFirst())) {
                return inPartners.getFirst();
            }
        }
        // The last cards: what takes, takes.
        if (hand.size() <= 3 && !masters.isEmpty()) {
            return richest(masters, contract);
        }
        // Partner named a suit: its own tricks first, then partner's suit.
        if (partners.isPresent() && !of(hand, partners.get()).isEmpty()) {
            if (!masters.isEmpty()) {
                return richest(masters, contract);
            }
            return weakest(of(hand, partners.get()), contract);
        }
        Optional<List<Card>> longSuit = longestSuit(hand, 3, null);
        // At без коз a long suit is worked on before the aces are cashed:
        // its top card if that takes, else a small one, and the aces stay
        // to stop the other suits and to get the lead back.
        if (contract == Contract.NO_TRUMPS && longSuit.isPresent()) {
            Card top = strongest(longSuit.get(), contract);
            return isMaster(view, top) ? top : weakest(longSuit.get(), contract);
        }
        // At всичко коз what takes is taken first, from the top: the jack,
        // then the nine. It does not pass under its own jack.
        if (!masters.isEmpty()) {
            return richest(masters, contract);
        }
        // Then a long suit is worked on with a small card, which gives up a
        // trick it was giving anyway and makes the rest.
        if (longSuit.isPresent()) {
            return weakest(longSuit.get(), contract);
        }
        return smallFromLongest(view, hand, null);
    }

    /** The suit partner led last: the one to give back when it has the lead. */
    private static Optional<Suit> ledByPartner(BelotBotView view) {
        Seat partner = view.seat().partner();
        Suit led = null;
        for (Trick trick : view.tricks()) {
            if (!trick.isEmpty() && trick.plays().getFirst().seat() == partner) {
                led = trick.ledSuit().orElse(led);
            }
        }
        return Optional.ofNullable(led);
    }

    /** Into the suit partner asked for: its own top card of it if that takes, so it is out of the way, else a small one. */
    private static Card toPartner(BelotBotView view, List<Card> inSuit) {
        Card top = strongest(inSuit, view.contract());
        return isMaster(view, top) ? top : weakest(inSuit, view.contract());
    }

    /**
     * A small card from its longest plain suit - but not a bare second-best
     * card (the nine at всичко коз, the ten otherwise), nor from under one
     * with a single card beside it: left alone, it may yet take a trick. A
     * suit its partner has thrown away comes last too: nothing waits there.
     */
    private static Card smallFromLongest(BelotBotView view, List<Card> hand, Suit trump) {
        Contract contract = view.contract();
        Set<Suit> partnerWantsNone = BelotBotReading.thrownAway(view, view.seat().partner());
        Card best = null;
        int bestLength = -1;
        for (Suit suit : Suit.values()) {
            if (suit == trump) {
                continue;
            }
            List<Card> cards = of(hand, suit);
            if (cards.isEmpty()) {
                continue;
            }
            boolean guarded = cards.size() <= 2
                    && cards.stream().anyMatch(card -> card.rank() == secondBest(contract, suit))
                    && !isMaster(view, strongest(cards, contract));
            int length = guarded || partnerWantsNone.contains(suit) ? 0 : cards.size();
            if (length > bestLength) {
                bestLength = length;
                best = weakest(cards, contract);
            }
        }
        return best != null ? best : least(view, hand);
    }

    /* ------------------------------------------------------------------
       Following
       ------------------------------------------------------------------ */

    private static Card follow(BelotBotView view) {
        Contract contract = view.contract();
        Seat me = view.seat();
        Trick trick = view.current();
        List<Card> legal = view.legal();
        boolean last = trick.plays().size() == Seat.values().length - 1;
        Play winning = TrickResolver.winning(trick, contract).orElseThrow();
        Suit led = trick.ledSuit().orElseThrow();
        List<Card> beating = legal.stream().filter(card -> TrickResolver.beatsAll(card, trick, contract)).toList();

        if (winning.seat().isPartnerOf(me)) {
            boolean sure = last || (isMaster(view, winning.card()) && !mayBeRuffed(view, led, me.next()));
            if (!sure) {
                // Partner led to it and the trick is not yet safe: its own
                // card that nothing beats takes it, and the suit goes back.
                Optional<Card> mine = last ? Optional.empty() : beating.stream()
                        .filter(card -> card.suit() == led && isMaster(view, card)
                                && !mayBeRuffed(view, led, me.next()))
                        .max(Comparator.comparingInt(card -> strength(card, contract)));
                return mine.orElseGet(() -> least(view, legal));
            }
            // Partner draws the trumps: the covered nine stays where it is.
            if (contract.trumpSuit().map(trump -> trump == led).orElse(false)) {
                return weakest(legal, contract);
            }
            return give(view, legal, led);
        }

        if (beating.isEmpty()) {
            return least(view, legal);
        }
        if (last) {
            // A plain suit under a trump contract is trumped the next time
            // round: its points are taken while they can be.
            boolean plain = contract.trumpSuit().map(trump -> trump != led).orElse(false);
            List<Card> inSuit = of(beating, led);
            return plain && !inSuit.isEmpty() ? richest(inSuit, contract)
                    : topOfRow(view, weakest(beating, contract));
        }
        // A card nothing left can beat takes the trick whatever comes after.
        Optional<Card> sure = beating.stream()
                .filter(card -> isMaster(view, card) && !mayBeRuffed(view, led, me.next()))
                .min(Comparator.comparingInt(card -> strength(card, contract)));
        if (sure.isPresent()) {
            return topOfRow(view, sure.get());
        }
        boolean third = trick.plays().size() == 2;
        if (third) {
            // Third hand high - with a card that has a chance to hold.
            Card top = strongest(beating, contract);
            return isTopTwo(top, contract) ? top : weakest(beating, contract);
        }
        // Second hand low, unless there are points on the table worth saving.
        int onTable = trick.plays().stream().mapToInt(play -> CardPoints.of(play.card(), contract)).sum();
        return onTable >= 10 ? weakest(beating, contract) : least(view, legal);
    }

    /** Points for a trick that is surely its side's - but not its trumps, nor its own sure tricks. */
    private static Card give(BelotBotView view, List<Card> legal, Suit led) {
        Contract contract = view.contract();
        Optional<Suit> trump = contract.trumpSuit();
        // Following the suit, it gives the richest it has of it: a ten under
        // partner's ace is ten points now, and no surer later.
        if (legal.stream().allMatch(card -> card.suit() == led)) {
            return richest(legal, contract);
        }
        Optional<Card> asking = asking(view, legal, led);
        if (asking.isPresent()) {
            return asking.get();
        }
        return legal.stream()
                .max(Comparator.<Card>comparingInt(card -> trump.map(suit -> suit == card.suit()).orElse(false) ? 0 : 1)
                        .thenComparingInt(card -> keepsATrick(view, card) ? 0 : 1)
                        .thenComparingInt(card -> CardPoints.of(card, contract))
                        .thenComparingInt(card -> -strength(card, contract)))
                .orElseThrow();
    }

    /**
     * The card that asks partner for a suit: the top card of a suit in which
     * it holds the next one too - cards in a row from the highest down - so
     * the suit is still its own once the card is gone, and its points are in
     * a trick already won. Thrown only on a trick that is surely its side's.
     * In a suit contract only once the other side is out of trumps: a suit
     * shown to them while they can trump it is a suit given to them.
     */
    private static Optional<Card> asking(BelotBotView view, List<Card> legal, Suit led) {
        Contract contract = view.contract();
        Optional<Suit> trump = contract.trumpSuit();
        if (trump.isPresent() && theyMayHoldTrumps(view, trump.get())) {
            return Optional.empty();
        }
        for (Suit suit : Suit.values()) {
            List<Card> cards = of(view.hand(), suit);
            if (suit == led || cards.size() < 2 || trump.map(of -> of == suit).orElse(false)) {
                continue;
            }
            Card top = strongest(cards, contract);
            Card next = strongest(cards.stream().filter(card -> !card.equals(top)).toList(), contract);
            if (top.rank() == BelotBotReading.top(contract, suit) && isMaster(view, next) && legal.contains(top)) {
                return Optional.of(top);
            }
        }
        return Optional.empty();
    }

    /** The least it can part with: no trump, no sure trick, few points, a small card. */
    private static Card least(BelotBotView view, List<Card> legal) {
        Contract contract = view.contract();
        Optional<Suit> trump = contract.trumpSuit();
        return legal.stream()
                .min(Comparator.<Card>comparingInt(card -> trump.map(suit -> suit == card.suit()).orElse(false) ? 1 : 0)
                        .thenComparingInt(card -> keepsATrick(view, card) ? 1 : 0)
                        .thenComparingInt(card -> CardPoints.of(card, contract))
                        .thenComparingInt(card -> strength(card, contract)))
                .orElseThrow();
    }

    /* ------------------------------------------------------------------
       What it can tell from the cards played
       ------------------------------------------------------------------ */

    /**
     * Nothing it has not seen beats this card in its suit - a card it knows
     * its partner to hold aside: that one takes the trick for the same side.
     */
    static boolean isMaster(BelotBotView view, Card card) {
        Contract contract = view.contract();
        int mine = strength(card, contract);
        Set<Card> withPartner = BelotBotReading.held(view).get(view.seat().partner());
        return view.unseen().stream()
                .noneMatch(other -> other.suit() == card.suit() && strength(other, contract) > mine
                        && !withPartner.contains(other));
    }

    /**
     * The highest of the cards it holds in a row up from this one - no card
     * it has not seen between them. They take the same tricks, so the top
     * one goes first: the jack before the nine, the ace before the ten.
     */
    private static Card topOfRow(BelotBotView view, Card card) {
        Contract contract = view.contract();
        List<Card> unseen = view.unseen();
        Card top = card;
        List<Card> higher = view.legal().stream()
                .filter(other -> other.suit() == card.suit() && strength(other, contract) > strength(card, contract))
                .sorted(Comparator.comparingInt(other -> strength(other, contract)))
                .toList();
        for (Card next : higher) {
            int from = strength(top, contract);
            int to = strength(next, contract);
            boolean gap = unseen.stream().anyMatch(other -> other.suit() == card.suit()
                    && strength(other, contract) > from && strength(other, contract) < to);
            if (gap) {
                break;
            }
            top = next;
        }
        return top;
    }

    /** A master the other side cannot trump either: a trick. */
    private static boolean sureTrick(BelotBotView view, Card card) {
        Seat me = view.seat();
        return isMaster(view, card)
                && !mayBeRuffed(view, card.suit(), me.next())
                && !mayBeRuffed(view, card.suit(), me.next().next().next());
    }

    /** A card worth holding on to when something else can go: a trick of its own later. */
    private static boolean keepsATrick(BelotBotView view, Card card) {
        return isMaster(view, card) && view.hand().size() > 2;
    }

    /** Whether this opponent, out of the suit, may trump it. */
    private static boolean mayBeRuffed(BelotBotView view, Suit suit, Seat opponent) {
        Optional<Suit> trump = view.contract().trumpSuit();
        if (trump.isEmpty() || trump.get() == suit) {
            return false;
        }
        Map<Seat, Set<Suit>> voids = view.voids();
        boolean outOfSuit = voids.get(opponent).contains(suit);
        // No trump left that it could hold: all played, or announced in other hands.
        Map<Seat, Set<Card>> held = BelotBotReading.held(view);
        boolean outOfTrumps = voids.get(opponent).contains(trump.get())
                || view.unseen().stream().filter(card -> card.suit() == trump.get())
                        .allMatch(card -> heldElsewhere(held, card, opponent));
        return outOfSuit && !outOfTrumps;
    }

    /** Whether the other side can still hold a trump. */
    private static boolean theyMayHoldTrumps(BelotBotView view, Suit trump) {
        Seat me = view.seat();
        Map<Seat, Set<Suit>> voids = view.voids();
        boolean bothOut = voids.get(me.next()).contains(trump) && voids.get(me.next().next().next()).contains(trump);
        Set<Card> withPartner = BelotBotReading.held(view).get(me.partner());
        return !bothOut && view.unseen().stream()
                .anyMatch(card -> card.suit() == trump && !withPartner.contains(card));
    }

    /** Whether this card is known to be in a hand other than this seat's. */
    private static boolean heldElsewhere(Map<Seat, Set<Card>> held, Card card, Seat notIn) {
        return held.entrySet().stream()
                .anyMatch(entry -> entry.getKey() != notIn && entry.getValue().contains(card));
    }

    /* ------------------------------------------------------------------ */

    private static List<Card> of(List<Card> cards, Suit suit) {
        return cards.stream().filter(card -> card.suit() == suit).toList();
    }

    /** Its longest suit of at least this many cards, the trump aside. */
    private static Optional<List<Card>> longestSuit(List<Card> hand, int atLeast, Suit trump) {
        List<Card> best = null;
        for (Suit suit : Suit.values()) {
            List<Card> cards = of(hand, suit);
            if (suit != trump && cards.size() >= atLeast && (best == null || cards.size() > best.size())) {
                best = cards;
            }
        }
        return Optional.ofNullable(best);
    }

    private static int strength(Card card, Contract contract) {
        return card.rank().strength(contract.isTrump(card.suit()));
    }

    private static Card strongest(List<Card> cards, Contract contract) {
        return cards.stream().max(Comparator.comparingInt(card -> strength(card, contract))).orElseThrow();
    }

    private static Card weakest(List<Card> cards, Contract contract) {
        return cards.stream().min(Comparator.comparingInt(card -> strength(card, contract))).orElseThrow();
    }

    private static Card richest(List<Card> cards, Contract contract) {
        return cards.stream()
                .max(Comparator.<Card>comparingInt(card -> CardPoints.of(card, contract))
                        .thenComparingInt(card -> strength(card, contract)))
                .orElseThrow();
    }

    /** The second card of a suit as this contract ranks it: the nine of a trump, the ten otherwise. */
    private static Rank secondBest(Contract contract, Suit suit) {
        return contract.isTrump(suit) ? Rank.NINE : Rank.TEN;
    }

    private static boolean isTopTwo(Card card, Contract contract) {
        boolean trump = contract.isTrump(card.suit());
        return card.rank() == (trump ? Rank.JACK : Rank.ACE) || card.rank() == secondBest(contract, card.suit());
    }
}
