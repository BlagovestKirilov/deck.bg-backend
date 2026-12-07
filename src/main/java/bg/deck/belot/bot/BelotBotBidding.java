package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Bidding;
import bg.deck.belot.engine.Card;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

import java.util.List;
import java.util.Optional;

/**
 * How the computer bids, from its first five cards.
 *
 * <p>The commonest mistake in the bidding is optimism: naming a contract
 * takes on a hard way of scoring - lose it by a point and the other side
 * writes the whole deal - so it bids only with clearly better cards than
 * average, not merely better ones.
 *
 * <ul>
 *   <li>A suit: the jack with two more trumps and an ace or ten outside; the
 *       jack and nine with a third; or four trumps to the nine. Not three to
 *       the nine.</li>
 *   <li>Без коз: at least two aces and four sure tricks in the five; three
 *       aces when its side does not play first.</li>
 *   <li>Всичко коз: two jacks at least, and more than two jacks and a nine;
 *       three bare jacks only when its side plays first.</li>
 *   <li>Over its partner's suit it never says без коз - the aces win in a
 *       suit too - and says всичко коз only with the hand for it.</li>
 *   <li>Over an opponent's suit it names its own with less - a jack, a second
 *       trump and an ace - but only a hand that could live with всичко коз,
 *       and not one that sits in their suit.</li>
 *   <li>Over an opponent's без коз it reaches for всичко коз more freely:
 *       better 26 than 35.</li>
 *   <li>Контра only when it expects to beat the contract well over two times
 *       in three.</li>
 *   <li>Four of a kind in five cards, jacks aside: the suit of the fifth
 *       card. Three of a kind is not counted on.</li>
 * </ul>
 */
final class BelotBotBidding {

    private BelotBotBidding() {
    }

    static BidAction choose(BelotBotView view) {
        Bidding bidding = view.bidding();
        Seat me = view.seat();
        List<BidAction> legal = bidding.legalActions();
        Optional<Seat> holder = bidding.holder();
        Optional<Contract> standing = bidding.contract();
        List<Card> hand = view.hand();

        BidAction pass = BidAction.pass(me);
        BidAction wanted;
        if (holder.isEmpty()) {
            wanted = opening(view).map(contract -> BidAction.bid(me, contract)).orElse(pass);
        } else if (holder.get() == me || holder.get().isPartnerOf(me)) {
            wanted = overPartner(view, standing.orElseThrow(), holder.get() == me);
        } else {
            wanted = overOpponent(view, standing.orElseThrow());
        }
        // Four of a kind in the five: the suit of the card left over.
        if (wanted.equals(pass)) {
            wanted = fourOfAKind(hand).map(suit -> BidAction.bid(me, contractOf(suit))).orElse(pass);
        }
        return legal.contains(wanted) ? wanted : pass;
    }

    /* ------------------------------------------------------------------
       Nobody has bid yet
       ------------------------------------------------------------------ */

    private static Optional<Contract> opening(BelotBotView view) {
        List<Card> hand = view.hand();
        if (allTrumps(hand, view.myPairIsFirst())) {
            return Optional.of(Contract.ALL_TRUMPS);
        }
        if (noTrumps(hand, view.myPairIsFirst())) {
            return Optional.of(Contract.NO_TRUMPS);
        }
        return bestSuit(hand, false).map(BelotBotBidding::contractOf);
    }

    /* ------------------------------------------------------------------
       Its own side holds the contract
       ------------------------------------------------------------------ */

    private static BidAction overPartner(BelotBotView view, Contract standing, boolean mine) {
        Seat me = view.seat();
        List<Card> hand = view.hand();
        // The other side said контра: back only with a good deal to spare.
        if (view.bidding().legalActions().contains(BidAction.recontra(me))) {
            boolean sure = mine && switch (standing) {
                case ALL_TRUMPS -> allTrumpsScore(hand) >= ALL_TRUMPS_FIRST + 3;
                case NO_TRUMPS -> sureTricks(hand) >= 5;
                default -> suitScore(hand, standing.trumpSuit().orElseThrow()) >= SUIT_STRONG + 3;
            };
            return sure ? BidAction.recontra(me) : BidAction.pass(me);
        }
        if (mine || standing.trumpSuit().isEmpty()) {
            return BidAction.pass(me);
        }
        // Partner named a suit. Всичко коз with the hand for it - a jack less
        // will do, partner has shown strength - and never без коз.
        if (allTrumpsScore(hand) >= ALL_TRUMPS_FIRST - 1 && jacks(hand) >= 2) {
            return BidAction.bid(me, Contract.ALL_TRUMPS);
        }
        // Its own suit only when it is clearly the better place to play, and
        // it has next to nothing in partner's.
        Suit partners = standing.trumpSuit().get();
        Optional<Suit> own = bestSuit(hand, false).filter(suit -> suit != partners);
        if (own.isPresent() && suitScore(hand, own.get()) >= SUIT_STRONG && count(hand, partners) <= 1) {
            return BidAction.bid(me, contractOf(own.get()));
        }
        return BidAction.pass(me);
    }

    /* ------------------------------------------------------------------
       The other side holds the contract
       ------------------------------------------------------------------ */

    private static BidAction overOpponent(BelotBotView view, Contract standing) {
        Seat me = view.seat();
        List<Card> hand = view.hand();
        boolean first = view.myPairIsFirst();

        if (standing == Contract.ALL_TRUMPS) {
            return allTrumpsScore(hand) >= ALL_TRUMPS_FIRST + 2 ? BidAction.contra(me) : BidAction.pass(me);
        }
        if (standing == Contract.NO_TRUMPS) {
            if (aces(hand) >= 3) {
                return BidAction.contra(me);
            }
            // Better 26 than 35: a risky всичко коз over a без коз it has nothing for.
            boolean reach = jacks(hand) >= 2 || (jacks(hand) >= 1 && count(hand, Rank.NINE) >= 2);
            return reach ? BidAction.bid(me, Contract.ALL_TRUMPS) : BidAction.pass(me);
        }

        Suit theirs = standing.trumpSuit().orElseThrow();
        // Enough against their suit to beat it well over two times in three.
        if (defenceAgainst(hand, theirs) >= 4) {
            return BidAction.contra(me);
        }
        // Всичко коз only with a hand that would have said it anyway - and,
        // when they play first, something to stop their suit with.
        boolean stopper = has(hand, theirs, Rank.JACK) || (has(hand, theirs, Rank.NINE) && count(hand, theirs) >= 2);
        if (allTrumps(hand, first) && (first || stopper)) {
            return BidAction.bid(me, Contract.ALL_TRUMPS);
        }
        // A suit of its own, with less than an opening - but not from a hand
        // that sits in theirs, and only one that could live with всичко коз.
        if (count(hand, theirs) >= 3) {
            return BidAction.pass(me);
        }
        Optional<Suit> own = bestSuit(hand, true).filter(suit -> suit != theirs);
        if (own.isPresent() && contractOf(own.get()).beats(standing)) {
            return BidAction.bid(me, contractOf(own.get()));
        }
        if (noTrumps(hand, first) && aces(hand) >= 3) {
            return BidAction.bid(me, Contract.NO_TRUMPS);
        }
        return BidAction.pass(me);
    }

    /* ------------------------------------------------------------------
       How good the five cards are
       ------------------------------------------------------------------ */

    /** A suit is opened from this. */
    private static final int SUIT_OPEN = 9;
    /** A suit named over an opponent's, with less. */
    private static final int SUIT_OVERCALL = 8;
    /** A suit worth playing in over partner's. */
    private static final int SUIT_STRONG = 13;
    /** Всичко коз when its side plays first; one more when it does not. */
    private static final int ALL_TRUMPS_FIRST = 9;

    /** The suit it would name, if any: the strongest that reaches the mark. */
    private static Optional<Suit> bestSuit(List<Card> hand, boolean overcall) {
        Suit best = null;
        int bestScore = 0;
        for (Suit suit : Suit.values()) {
            int score = suitScore(hand, suit);
            boolean enough = score >= (overcall ? SUIT_OVERCALL : SUIT_OPEN) && suitShape(hand, suit, overcall);
            if (enough && score > bestScore) {
                best = suit;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The shapes worth naming a suit with: the jack and two more with an ace
     * or ten outside; the jack and nine with a third; four to the jack or the
     * nine. Over an opponent: the jack, a second trump and an ace outside.
     */
    private static boolean suitShape(List<Card> hand, Suit suit, boolean overcall) {
        int length = count(hand, suit);
        boolean jack = has(hand, suit, Rank.JACK);
        boolean nine = has(hand, suit, Rank.NINE);
        boolean outside = hand.stream().anyMatch(card -> card.suit() != suit
                && (card.rank() == Rank.ACE || card.rank() == Rank.TEN));
        boolean aceOutside = hand.stream().anyMatch(card -> card.suit() != suit && card.rank() == Rank.ACE);
        if (jack && nine && length >= 3) {
            return true;
        }
        if (length >= 4 && (jack || nine)) {
            return true;
        }
        if (jack && length >= 3 && outside) {
            return true;
        }
        return overcall && jack && length >= 2 && aceOutside;
    }

    /** Trumps by what they are worth as trumps, their length, and the aces and tens beside them. */
    private static int suitScore(List<Card> hand, Suit suit) {
        int score = 0;
        for (Card card : hand) {
            if (card.suit() == suit) {
                score += switch (card.rank()) {
                    case JACK -> 5;
                    case NINE -> 4;
                    case ACE -> 3;
                    case TEN -> 2;
                    default -> 1;
                };
            } else if (card.rank() == Rank.ACE) {
                score += 3;
            } else if (card.rank() == Rank.TEN) {
                score += 2;
            }
        }
        // Length is strength of its own: four trumps outlast the other side's.
        if (count(hand, suit) >= 4) {
            score += 3;
        }
        return score;
    }

    private static boolean allTrumps(List<Card> hand, boolean first) {
        if (jacks(hand) < 2) {
            return false;
        }
        return allTrumpsScore(hand) >= (first ? ALL_TRUMPS_FIRST : ALL_TRUMPS_FIRST + 1);
    }

    /**
     * A jack is three; a nine beside its jack two, a nine with any card beside
     * it one; an ace beside its jack one. Two jacks and a nine come to eight,
     * and are passed; three bare jacks come to nine.
     */
    private static int allTrumpsScore(List<Card> hand) {
        int score = 0;
        for (Suit suit : Suit.values()) {
            boolean jack = has(hand, suit, Rank.JACK);
            boolean nine = has(hand, suit, Rank.NINE);
            int length = count(hand, suit);
            if (jack) {
                score += 3;
            }
            if (nine) {
                score += jack ? 2 : (length >= 2 ? 1 : 0);
            }
            if (jack && has(hand, suit, Rank.ACE)) {
                score += 1;
            }
        }
        return score;
    }

    private static boolean noTrumps(List<Card> hand, boolean first) {
        int aces = aces(hand);
        return aces >= (first ? 2 : 3) && sureTricks(hand) >= 4;
    }

    /** Tricks nobody can take from it at без коз: an ace, the ten under it, the king under those. */
    private static int sureTricks(List<Card> hand) {
        int tricks = 0;
        for (Suit suit : Suit.values()) {
            if (!has(hand, suit, Rank.ACE)) {
                continue;
            }
            tricks++;
            if (has(hand, suit, Rank.TEN)) {
                tricks++;
                if (has(hand, suit, Rank.KING)) {
                    tricks++;
                }
            }
        }
        return tricks;
    }

    /** Tricks it expects against their suit: its trumps that take, and its aces. */
    private static int defenceAgainst(List<Card> hand, Suit theirs) {
        int tricks = 0;
        if (has(hand, theirs, Rank.JACK)) {
            tricks++;
        }
        if (has(hand, theirs, Rank.NINE) && count(hand, theirs) >= 2) {
            tricks++;
        }
        for (Suit suit : Suit.values()) {
            if (suit != theirs && has(hand, suit, Rank.ACE)) {
                tricks++;
            }
        }
        return tricks;
    }

    /** Four cards of one rank, jacks aside: the suit of the fifth. */
    private static Optional<Suit> fourOfAKind(List<Card> hand) {
        for (Rank rank : Rank.values()) {
            if (rank != Rank.JACK && rank != Rank.SEVEN && rank != Rank.EIGHT && count(hand, rank) == 4) {
                return hand.stream().filter(card -> card.rank() != rank).map(Card::suit).findFirst();
            }
        }
        return Optional.empty();
    }

    private static Contract contractOf(Suit suit) {
        return switch (suit) {
            case CLUBS -> Contract.CLUBS;
            case DIAMONDS -> Contract.DIAMONDS;
            case HEARTS -> Contract.HEARTS;
            case SPADES -> Contract.SPADES;
        };
    }

    private static int jacks(List<Card> hand) {
        return count(hand, Rank.JACK);
    }

    private static int aces(List<Card> hand) {
        return count(hand, Rank.ACE);
    }

    private static int count(List<Card> hand, Suit suit) {
        return (int) hand.stream().filter(card -> card.suit() == suit).count();
    }

    private static int count(List<Card> hand, Rank rank) {
        return (int) hand.stream().filter(card -> card.rank() == rank).count();
    }

    private static boolean has(List<Card> hand, Suit suit, Rank rank) {
        return hand.contains(new Card(suit, rank));
    }
}
