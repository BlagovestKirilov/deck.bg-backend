package bg.deck.santase.bot;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static bg.deck.santase.bot.SantaseBotCards.NONE;
import static bg.deck.santase.bot.SantaseBotCards.beats;
import static bg.deck.santase.bot.SantaseBotCards.bit;
import static bg.deck.santase.bot.SantaseBotCards.count;
import static bg.deck.santase.bot.SantaseBotCards.gamePoints;
import static bg.deck.santase.bot.SantaseBotCards.has;
import static bg.deck.santase.bot.SantaseBotCards.isKingOrQueen;
import static bg.deck.santase.bot.SantaseBotCards.partner;
import static bg.deck.santase.bot.SantaseBotCards.points;
import static bg.deck.santase.bot.SantaseBotCards.suit;
import static bg.deck.santase.bot.SantaseBotCards.suitMask;

/**
 * The deal's last part played out to the end, every way it can go.
 *
 * <p>Once nothing is left to draw, every card must be answered by the rules -
 * the same suit and higher if possible, else a trump - and the play is a
 * puzzle with an answer. When the deck ran out the computer, remembering
 * every card played, knows the opponent's hand exactly, and searches it
 * exactly. When the deck was closed it knows only which cards are unseen, so
 * it plays out the hands the opponent may hold and takes what does best over
 * them all.
 *
 * <p>Both sides are taken to play their best, and to say 66 the moment they
 * may: at their lead, once they have it.
 */
final class SantaseBotEndgame {

    /** A deal's result as a number: game points first, then the margin of points in the deal. */
    private static final int GAME_POINT = 512;
    private static final int MARGIN_CAP = 200;
    private static final int INFINITY = Integer.MAX_VALUE / 2;

    private final int trump;
    /** 0 the deck is open, 1 the computer closed it, 2 the opponent did. */
    private final int closedBy;

    private SantaseBotEndgame(int trump, int closedBy) {
        this.trump = trump;
        this.closedBy = closedBy;
    }

    /**
     * The card that does best from here, over every hand the opponent may hold.
     * Leading, a king or queen whose partner it holds is worth its 20 or 40 on
     * top - unless that was announced already this turn.
     */
    static int bestCard(SantaseBotView view, Random random) {
        SantaseBotEndgame search = new SantaseBotEndgame(view.trump(), closedBy(view));
        int[] actions = rootActions(view);
        long[] gamePoints = new long[actions.length];
        long[] margins = new long[actions.length];
        List<Integer> hands = opponentHands(view, random);
        for (int opponent : hands) {
            for (int i = 0; i < actions.length; i++) {
                int value = search.afterRoot(view, opponent, actions[i]);
                int points = Math.floorDiv(value + GAME_POINT / 2, GAME_POINT);
                gamePoints[i] += points;
                margins[i] += value - points * GAME_POINT;
            }
        }
        // The most game points first; then the deal's points. Winning, every
        // point taken now is one the opponent cannot take back, so the most
        // points decide. Losing, a point or two either way decides nothing:
        // of the moves that end the same against best play it plays as a
        // player who hopes the opponent slips - a plain card before a trump,
        // a small card before a big one. A lost deal used to give its ten of
        // trumps to an ace it knew of, only because that came first.
        long topGame = Long.MIN_VALUE;
        for (long each : gamePoints) {
            topGame = Math.max(topGame, each);
        }
        long topMargin = Long.MIN_VALUE;
        for (int i = 0; i < actions.length; i++) {
            if (gamePoints[i] == topGame) {
                topMargin = Math.max(topMargin, margins[i]);
            }
        }
        long slack = topGame < 0 ? (long) SantaseBotConstants.MARGIN_SLACK * hands.size() : 0;
        int best = -1;
        for (int i = 0; i < actions.length; i++) {
            if (gamePoints[i] != topGame || margins[i] < topMargin - slack) {
                continue;
            }
            if (best < 0) {
                best = i;
                continue;
            }
            boolean tied = slack > 0 || margins[i] == margins[best];
            // Leading a deal it is winning, of cards that end the same it
            // leads from the top - the ace before the ten. Otherwise it keeps
            // what it can: a plain card before a trump, the smaller first.
            boolean preferred = view.leading() && slack == 0
                    ? points(actions[i]) > points(actions[best])
                    : keptBefore(actions[i], actions[best], view.trump());
            if (slack == 0 && margins[i] > margins[best] || tied && preferred) {
                best = i;
            }
        }
        return actions[best];
    }

    /** Of two moves that end the same, whether this one keeps more: a plain card over a trump, then the smaller. */
    private static boolean keptBefore(int card, int other, int trump) {
        boolean trumpCard = suit(card) == trump;
        boolean trumpOther = suit(other) == trump;
        if (trumpCard != trumpOther) {
            return !trumpCard;
        }
        return points(card) < points(other);
    }

    /**
     * How often closing the deck now wins the deal, over the hands the
     * opponent may hold: the share of them in which the computer, closing and
     * playing on, ends up the deal's winner.
     */
    static double closeWinRate(SantaseBotView view, Random random) {
        SantaseBotEndgame search = new SantaseBotEndgame(view.trump(), 1);
        List<Integer> hands = opponentHands(view, random);
        int wins = 0;
        for (int opponent : hands) {
            int value = search.node(view.hand(), opponent, true, NONE, view.myScore(), view.opponentScore(),
                    view.iTook(), view.opponentTook(), -INFINITY, INFINITY);
            if (value > 0) {
                wins++;
            }
        }
        return hands.isEmpty() ? 0 : (double) wins / hands.size();
    }

    private static int closedBy(SantaseBotView view) {
        if (!view.closed()) {
            return 0;
        }
        return view.closedByMe() ? 1 : 2;
    }

    /** The cards it may play now: any it leads with, or the answers the rules allow. */
    private static int[] rootActions(SantaseBotView view) {
        int choices = view.leading()
                ? view.playable()
                : legalAnswers(view.playable(), view.opponentLed(), view.trump());
        int[] actions = new int[count(choices)];
        int i = 0;
        for (int rest = choices; rest != 0; rest &= rest - 1) {
            actions[i++] = Integer.numberOfTrailingZeros(rest);
        }
        return actions;
    }

    /** The value of the deal after the computer plays this card first, against this opponent's hand. */
    private int afterRoot(SantaseBotView view, int opponent, int card) {
        int hand = view.hand();
        if (!view.leading()) {
            return afterTrick(hand & ~bit(card), opponent, true, view.opponentLed(), card,
                    view.myScore(), view.opponentScore(), view.iTook(), view.opponentTook());
        }
        int score = view.myScore();
        if (!view.announcedThisTurn()) {
            score += marriageBonus(hand, card);
        }
        if (score >= SantaseBotConstants.WINNING_SCORE) {
            return declared(true, score, view.opponentScore(), view.opponentTook());
        }
        return node(hand & ~bit(card), opponent, true, card, score, view.opponentScore(),
                view.iTook(), view.opponentTook(), -INFINITY, INFINITY);
    }

    /**
     * One position, valued for the computer.
     *
     * @param me       the computer's hand
     * @param opp      the opponent's
     * @param meLeads  the computer leads this trick
     * @param led      the card led, or none when the leader is still to play
     */
    private int node(int me, int opp, boolean meLeads, int led, int myScore, int oppScore,
                     boolean myTook, boolean oppTook, int alpha, int beta) {
        if (led == NONE) {
            return leaderNode(me, opp, meLeads, myScore, oppScore, myTook, oppTook, alpha, beta);
        }
        return answerNode(me, opp, meLeads, led, myScore, oppScore, myTook, oppTook, alpha, beta);
    }

    private int leaderNode(int me, int opp, boolean meLeads, int myScore, int oppScore,
                           boolean myTook, boolean oppTook, int alpha, int beta) {
        // 66 is said at once: the deal is the leader's.
        if (meLeads && myScore >= SantaseBotConstants.WINNING_SCORE) {
            return declared(true, myScore, oppScore, oppTook);
        }
        if (!meLeads && oppScore >= SantaseBotConstants.WINNING_SCORE) {
            return declared(false, oppScore, myScore, myTook);
        }

        int hand = meLeads ? me : opp;
        int best = meLeads ? -INFINITY : INFINITY;
        // Strong cards first: they settle a line soonest.
        for (int card = 23; card >= 0; card--) {
            if (!has(hand, card)) {
                continue;
            }
            int bonus = marriageBonus(hand, card);
            int value;
            if (meLeads) {
                int score = myScore + bonus;
                value = score >= SantaseBotConstants.WINNING_SCORE
                        ? declared(true, score, oppScore, oppTook)
                        : answerNode(me & ~bit(card), opp, true, card, score, oppScore, myTook, oppTook, alpha, beta);
                best = Math.max(best, value);
                alpha = Math.max(alpha, value);
            } else {
                int score = oppScore + bonus;
                value = score >= SantaseBotConstants.WINNING_SCORE
                        ? declared(false, score, myScore, myTook)
                        : answerNode(me, opp & ~bit(card), false, card, myScore, score, myTook, oppTook, alpha, beta);
                best = Math.min(best, value);
                beta = Math.min(beta, value);
            }
            if (alpha >= beta) {
                break;
            }
        }
        return best;
    }

    private int answerNode(int me, int opp, boolean meLeads, int led, int myScore, int oppScore,
                           boolean myTook, boolean oppTook, int alpha, int beta) {
        boolean myAnswer = !meLeads;
        int hand = myAnswer ? me : opp;
        int answers = legalAnswers(hand, led, trump);
        int best = myAnswer ? -INFINITY : INFINITY;
        for (int card = 23; card >= 0; card--) {
            if (!has(answers, card)) {
                continue;
            }
            int value = myAnswer
                    ? afterTrick(me & ~bit(card), opp, true, led, card, myScore, oppScore, myTook, oppTook, alpha, beta)
                    : afterTrick(me, opp & ~bit(card), false, led, card, myScore, oppScore, myTook, oppTook, alpha, beta);
            if (myAnswer) {
                best = Math.max(best, value);
                alpha = Math.max(alpha, value);
            } else {
                best = Math.min(best, value);
                beta = Math.min(beta, value);
            }
            if (alpha >= beta) {
                break;
            }
        }
        return best;
    }

    private int afterTrick(int me, int opp, boolean iAnswered, int led, int answer,
                           int myScore, int oppScore, boolean myTook, boolean oppTook) {
        return afterTrick(me, opp, iAnswered, led, answer, myScore, oppScore, myTook, oppTook, -INFINITY, INFINITY);
    }

    /** The trick taken: points to its taker, who leads next - or the deal's end, after the last. */
    private int afterTrick(int me, int opp, boolean iAnswered, int led, int answer,
                           int myScore, int oppScore, boolean myTook, boolean oppTook, int alpha, int beta) {
        boolean answerWins = beats(answer, led, trump);
        boolean iWin = iAnswered == answerWins;
        int trick = points(led) + points(answer);
        if (iWin) {
            myScore += trick;
            myTook = true;
        } else {
            oppScore += trick;
            oppTook = true;
        }
        if (me == 0 && opp == 0) {
            return lastTrickTaken(iWin, myScore, oppScore, myTook, oppTook);
        }
        return leaderNode(me, opp, iWin, myScore, oppScore, myTook, oppTook, alpha, beta);
    }

    /**
     * The cards are out and nobody said 66. A closed deck is the closer's if
     * they reached 66, and three game points to the other if not; an open one
     * is won by whoever took the last trick.
     */
    private int lastTrickTaken(boolean iTookLast, int myScore, int oppScore, boolean myTook, boolean oppTook) {
        if (closedBy == 1) {
            return myScore >= SantaseBotConstants.WINNING_SCORE
                    ? result(gamePoints(oppScore, oppTook), myScore, oppScore)
                    : result(-SantaseBotConstants.FAILED_CLOSE_POINTS, myScore, oppScore);
        }
        if (closedBy == 2) {
            return oppScore >= SantaseBotConstants.WINNING_SCORE
                    ? result(-gamePoints(myScore, myTook), myScore, oppScore)
                    : result(SantaseBotConstants.FAILED_CLOSE_POINTS, myScore, oppScore);
        }
        return iTookLast
                ? result(gamePoints(oppScore, oppTook), myScore, oppScore)
                : result(-gamePoints(myScore, myTook), myScore, oppScore);
    }

    /**
     * 66 said by the computer or by the opponent. Said against a close by the
     * other side, it is that close failing: three, whatever the scores.
     */
    private int declared(boolean byMe, int declarerScore, int otherScore, boolean otherTook) {
        boolean againstTheirClose = byMe ? closedBy == 2 : closedBy == 1;
        int gamePoints = againstTheirClose
                ? SantaseBotConstants.FAILED_CLOSE_POINTS
                : gamePoints(otherScore, otherTook);
        return byMe
                ? result(gamePoints, declarerScore, otherScore)
                : result(-gamePoints, otherScore, declarerScore);
    }

    private static int result(int gamePoints, int myScore, int oppScore) {
        int margin = Math.clamp(myScore - oppScore, -MARGIN_CAP, MARGIN_CAP);
        return gamePoints * GAME_POINT + margin;
    }

    /** What leading this card announces: 40 or 20 with its partner in the same hand, nothing otherwise. */
    private int marriageBonus(int hand, int card) {
        if (!isKingOrQueen(card) || !has(hand, partner(card))) {
            return 0;
        }
        return suit(card) == trump ? SantaseBotConstants.FORTY : SantaseBotConstants.TWENTY;
    }

    /**
     * What a hand may answer a led card with once nothing is left to draw: a
     * higher card of the suit if it has one, else any of the suit; with none of
     * the suit, a trump - unless a trump was led; with neither, anything.
     */
    static int legalAnswers(int hand, int led, int trump) {
        int sameSuit = hand & suitMask(suit(led));
        if (sameSuit != 0) {
            int higher = sameSuit & ~((bit(led) << 1) - 1);
            return higher != 0 ? higher : sameSuit;
        }
        if (suit(led) == trump) {
            return hand;
        }
        int trumps = hand & suitMask(trump);
        return trumps != 0 ? trumps : hand;
    }

    /**
     * The hands the opponent may hold: the one there is, when every unseen card
     * is in it; else every way of taking its size from the unseen cards, or a
     * fair sample of them when there are too many.
     */
    private static List<Integer> opponentHands(SantaseBotView view, Random random) {
        // What it knows they hold is in every hand; the rest is drawn from
        // the cards it cannot place.
        int known = view.opponentKnown() & view.unseen();
        int open = view.unseen() & ~known;
        int[] cards = new int[count(open)];
        int n = 0;
        for (int rest = open; rest != 0; rest &= rest - 1) {
            cards[n++] = Integer.numberOfTrailingZeros(rest);
        }
        int k = Math.clamp(view.opponentHandSize() - count(known), 0, n);
        List<Integer> hands = new ArrayList<>();
        if (binomial(n, k) <= SantaseBotConstants.SAMPLES) {
            collect(cards, k, 0, known, hands);
            return hands;
        }
        for (int s = 0; s < SantaseBotConstants.SAMPLES; s++) {
            int[] deck = cards.clone();
            int hand = known;
            for (int i = 0; i < k; i++) {
                int j = i + random.nextInt(n - i);
                int swap = deck[i];
                deck[i] = deck[j];
                deck[j] = swap;
                hand |= bit(deck[i]);
            }
            hands.add(hand);
        }
        return hands;
    }

    private static void collect(int[] cards, int left, int from, int hand, List<Integer> out) {
        if (left == 0) {
            out.add(hand);
            return;
        }
        for (int i = from; i <= cards.length - left; i++) {
            collect(cards, left - 1, i + 1, hand | bit(cards[i]), out);
        }
    }

    private static long binomial(int n, int k) {
        long value = 1;
        for (int i = 1; i <= k; i++) {
            value = value * (n - k + i) / i;
        }
        return value;
    }
}
