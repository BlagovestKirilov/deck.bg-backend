package bg.deck.santase.bot;

import java.util.Random;

import static bg.deck.santase.bot.SantaseBotCards.JACK;
import static bg.deck.santase.bot.SantaseBotCards.KING;
import static bg.deck.santase.bot.SantaseBotCards.NINE;
import static bg.deck.santase.bot.SantaseBotCards.NONE;
import static bg.deck.santase.bot.SantaseBotCards.QUEEN;
import static bg.deck.santase.bot.SantaseBotCards.TEN;
import static bg.deck.santase.bot.SantaseBotCards.beats;
import static bg.deck.santase.bot.SantaseBotCards.code;
import static bg.deck.santase.bot.SantaseBotCards.has;
import static bg.deck.santase.bot.SantaseBotCards.isKingOrQueen;
import static bg.deck.santase.bot.SantaseBotCards.partner;
import static bg.deck.santase.bot.SantaseBotCards.points;
import static bg.deck.santase.bot.SantaseBotCards.pointsOf;
import static bg.deck.santase.bot.SantaseBotCards.rank;
import static bg.deck.santase.bot.SantaseBotCards.suit;
import static bg.deck.santase.bot.SantaseBotCards.suitMask;

/**
 * How the computer plays сантасе: its next action, from what it sees.
 *
 * <p>In order, when it leads:
 * <ol>
 *   <li>66 is said the moment it has it, and never without it - saying it
 *       short gives the opponent three game points.</li>
 *   <li>The nine of trumps is always exchanged when it may be.</li>
 *   <li>Once nothing is left to draw, the rest of the deal is searched to the
 *       end ({@link SantaseBotEndgame}): it knows which cards have not been
 *       played and goes for the opponent's whenever it can take them.</li>
 *   <li>The deck is closed only when closing wins almost whatever the opponent
 *       holds.</li>
 *   <li>A 20 or 40 is announced at the first lead that allows it - a 40 before
 *       a 20 - and if that brings it to 66, 66 is said straight after. Held
 *       back, a marriage can be broken: the deck closed or run out, and the
 *       king or queen forced out on the opponent's lead.</li>
 *   <li>Otherwise it leads its cheapest card: a nine or a jack of a plain suit,
 *       a king or queen whose partner is gone. A king or queen whose partner
 *       may still come is kept for it. Aces and tens are led only when nothing
 *       unseen can take them, and trumps are not led to draw the opponent's:
 *       with the deck open nothing has to be answered.</li>
 * </ol>
 *
 * <p>Answering with the deck open: an ace or ten led - an offer - is taken, by
 * a higher card of the suit or else by a small trump; anything less is not
 * trumped, only taken when a card of the suit takes it surely, and otherwise
 * answered with the cheapest card. A 20 or 40 held is never broken.
 */
final class SantaseBotBrain {

    /** Never: the cost of breaking a 20 or 40 that is held. */
    private static final int NEVER = 1_000;
    /** A ten's points: a card led worth this much or more is an offer worth a trump. */
    private static final int TEN_POINTS = 10;
    /**
     * The cost of leading the ace of trumps, or a ten of trumps nothing can
     * beat, short of 66: above any plain card, so they are led only when
     * nothing else is left.
     */
    private static final int TRUMP_KEPT = 60;

    private SantaseBotBrain() {
    }

    static SantaseBotDecision decide(SantaseBotView view, Random random) {
        return view.leading() ? lead(view, random) : answer(view, random);
    }

    private static SantaseBotDecision lead(SantaseBotView view, Random random) {
        if (view.myScore() >= SantaseBotConstants.WINNING_SCORE) {
            return SantaseBotDecision.of(SantaseBotActionKind.DECLARE);
        }
        // Announced already this turn: one of its two cards is played.
        if (view.announcedThisTurn()) {
            return SantaseBotDecision.play(view.endgame()
                    ? SantaseBotEndgame.bestCard(view, random)
                    : cheapest(view.playable()));
        }
        int nine = code(view.trump(), NINE);
        if (view.mayExchangeOrClose() && view.faceUpTrump() != NONE && has(view.hand(), nine)) {
            return SantaseBotDecision.of(SantaseBotActionKind.EXCHANGE);
        }
        if (view.endgame()) {
            int card = SantaseBotEndgame.bestCard(view, random);
            return announces(view, card) ? SantaseBotDecision.announce(card) : SantaseBotDecision.play(card);
        }
        int marriage = marriageToAnnounce(view);
        // A 20 or 40 that brings it to 66 is announced, and 66 said, at once.
        if (marriage != NONE && view.myScore() + marriageValue(view, marriage) >= SantaseBotConstants.WINNING_SCORE) {
            return SantaseBotDecision.announce(marriage);
        }
        if (view.mayExchangeOrClose() && worthClosing(view, random)) {
            return SantaseBotDecision.of(SantaseBotActionKind.CLOSE);
        }
        if (marriage != NONE) {
            return SantaseBotDecision.announce(marriage);
        }
        return SantaseBotDecision.play(openLead(view));
    }

    private static SantaseBotDecision answer(SantaseBotView view, Random random) {
        return SantaseBotDecision.play(view.endgame()
                ? SantaseBotEndgame.bestCard(view, random)
                : openAnswer(view));
    }

    /** Leading this card announces its 20 or 40. */
    private static boolean announces(SantaseBotView view, int card) {
        return view.announceAllowed() && isKingOrQueen(card) && has(view.hand(), partner(card));
    }

    /**
     * The queen of a 20 or 40 it holds, the 40 first, when one may be
     * announced. Announced with the queen, which is then the card led: the
     * cheaper of the two to lose.
     */
    private static int marriageToAnnounce(SantaseBotView view) {
        if (!view.announceAllowed()) {
            return NONE;
        }
        int forty = code(view.trump(), QUEEN);
        if (has(view.hand(), forty) && has(view.hand(), partner(forty))) {
            return forty;
        }
        for (int suit = 0; suit < 4; suit++) {
            int queen = code(suit, QUEEN);
            if (has(view.hand(), queen) && has(view.hand(), partner(queen))) {
                return queen;
            }
        }
        return NONE;
    }

    /**
     * Closing pays only when it wins nearly every way the opponent's hand may
     * be. Not weighed at all unless its points and what it holds come close to
     * 66.
     */
    private static boolean worthClosing(SantaseBotView view, Random random) {
        int reach = view.myScore() + pointsOf(view.hand()) + heldMarriages(view);
        if (reach < SantaseBotConstants.CLOSE_REACH) {
            return false;
        }
        return SantaseBotEndgame.closeWinRate(view, random) >= SantaseBotConstants.CLOSE_WIN_RATE;
    }

    private static int marriageValue(SantaseBotView view, int card) {
        return suit(card) == view.trump() ? SantaseBotConstants.FORTY : SantaseBotConstants.TWENTY;
    }

    private static int heldMarriages(SantaseBotView view) {
        int total = 0;
        for (int suit = 0; suit < 4; suit++) {
            if (has(view.hand(), code(suit, QUEEN)) && has(view.hand(), code(suit, KING))) {
                total += suit == view.trump() ? SantaseBotConstants.FORTY : SantaseBotConstants.TWENTY;
            }
        }
        return total;
    }

    /* ------------------------------------------------------------------
       The deck open: leading
       ------------------------------------------------------------------ */

    /** The card that costs least to lead. */
    static int openLead(SantaseBotView view) {
        int best = NONE;
        int bestCost = Integer.MAX_VALUE;
        for (int card = 0; card < 24; card++) {
            if (!has(view.playable(), card)) {
                continue;
            }
            int cost = leadCost(view, card);
            if (cost < bestCost || cost == bestCost && points(card) < points(best)) {
                best = card;
                bestCost = cost;
            }
        }
        return best;
    }

    private static int leadCost(SantaseBotView view, int card) {
        if (marriageHeld(view, card)) {
            return NEVER;
        }
        boolean trump = suit(card) == view.trump();
        boolean partnerMayCome = partnerMayCome(view, card);
        boolean sure = sureWinner(view, card);
        // A sure trick that brings it to 66: taken now, and 66 said at the next lead.
        if (sure && view.myScore() + points(card) >= SantaseBotConstants.WINNING_SCORE) {
            return 0;
        }
        if (!trump) {
            if (sure) {
                return 1;
            }
            return switch (rank(card)) {
                case NINE -> 2;
                case JACK -> 3;
                case QUEEN, KING -> partnerMayCome ? 30 : 6 + points(card);
                case TEN -> 40;
                default -> 35;
            };
        }
        // Trumps are not led while the deck is open - nothing has to be
        // answered yet, so a trump led only spends itself on whatever the
        // opponent throws. Every one costs more than any plain card; they go
        // when nothing else is left. The ace before the ten: led from the top.
        return switch (rank(card)) {
            case NINE -> 55;
            case JACK -> 50;
            case QUEEN, KING -> partnerMayCome ? 70 : 52;
            case TEN -> sure ? TRUMP_KEPT + 5 : 65;
            default -> TRUMP_KEPT;
        };
    }

    /** Nothing it has not seen could take this card if it led it. */
    private static boolean sureWinner(SantaseBotView view, int card) {
        for (int other = 0; other < 24; other++) {
            if (has(view.unseen(), other) && beats(other, card, view.trump())) {
                return false;
            }
        }
        return true;
    }

    /* ------------------------------------------------------------------
       The deck open: answering
       ------------------------------------------------------------------ */

    /** The answer that gains most, or loses least, for what it spends. */
    static int openAnswer(SantaseBotView view) {
        int led = view.opponentLed();
        int best = pickAnswer(view, led, true);
        return best != NONE ? best : pickAnswer(view, led, false);
    }

    private static int pickAnswer(SantaseBotView view, int led, boolean trumpOnlyOffers) {
        boolean hasPlain = (view.playable() & ~suitMask(view.trump())) != 0;
        int best = NONE;
        int bestValue = Integer.MIN_VALUE;
        for (int card = 0; card < 24; card++) {
            if (!has(view.playable(), card)) {
                continue;
            }
            boolean trump = suit(card) == view.trump();
            boolean wins = beats(card, led, view.trump());
            // Trumps are spent on offers - an ace or a ten - and not on less.
            if (trumpOnlyOffers && trump && hasPlain && points(led) < TEN_POINTS) {
                continue;
            }
            int trick = points(led) + points(card);
            int value = (wins ? trick : -trick) - spendCost(view, card);
            if (wins && view.myScore() + trick >= SantaseBotConstants.WINNING_SCORE) {
                value += SantaseBotConstants.REACHES_66;
            }
            if (value > bestValue || value == bestValue && points(card) < points(best)) {
                best = card;
                bestValue = value;
            }
        }
        return best;
    }

    /** What giving this card up costs it for the rest of the deal. */
    private static int spendCost(SantaseBotView view, int card) {
        if (marriageHeld(view, card)) {
            return NEVER;
        }
        boolean partnerMayCome = partnerMayCome(view, card);
        if (suit(card) != view.trump()) {
            return switch (rank(card)) {
                case NINE -> 0;
                case JACK -> 1;
                case QUEEN, KING -> partnerMayCome ? 12 : 2;
                case TEN -> 9;
                default -> 8;
            };
        }
        return switch (rank(card)) {
            // Worth what it can still be exchanged for.
            case NINE -> 8 + (exchangeStillPossible(view) ? points(view.faceUpTrump()) * 3 / 2 : 0);
            case JACK -> 8;
            case QUEEN, KING -> partnerMayCome ? 25 : 10;
            case TEN -> 18;
            default -> 20;
        };
    }

    /* ------------------------------------------------------------------ */

    /** A king or queen whose partner it holds too: a 20 or 40 in the hand. */
    private static boolean marriageHeld(SantaseBotView view, int card) {
        return isKingOrQueen(card) && has(view.hand(), partner(card));
    }

    /**
     * A king or queen whose partner it may still get: unseen, so possibly in
     * the deck, or the trump card face up, which the nine can take.
     */
    private static boolean partnerMayCome(SantaseBotView view, int card) {
        if (!isKingOrQueen(card)) {
            return false;
        }
        int other = partner(card);
        return has(view.unseen(), other) || other == view.faceUpTrump();
    }

    private static boolean exchangeStillPossible(SantaseBotView view) {
        return view.faceUpTrump() != NONE && rank(view.faceUpTrump()) != NINE
                && view.deckSize() > 2 && !view.closed();
    }

    /** The card worth least, of a set. */
    private static int cheapest(int cards) {
        int best = NONE;
        for (int card = 0; card < 24; card++) {
            if (has(cards, card) && (best == NONE || points(card) < points(best))) {
                best = card;
            }
        }
        return best;
    }
}
