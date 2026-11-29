package bg.deck.tabla.bot;

import bg.deck.tabla.engine.BackgammonRules;
import bg.deck.tabla.engine.BoardState;
import bg.deck.tabla.engine.Dice;
import bg.deck.tabla.engine.Hop;
import bg.deck.tabla.engine.MoverView;
import bg.deck.tabla.enums.Side;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * How the computer plays a roll: every legal way to play it is tried, the
 * position each one leaves is scored, and the best is played - or, now and
 * then, one close to it, as an average player would.
 *
 * <p>Built only on the rules engine ({@link BackgammonRules}): a move it
 * chooses is one a player could have chosen, so it can never play an illegal
 * turn. No Spring, no database - a position in, a list of hops out.
 */
public final class TablaBotBrain {

    private TablaBotBrain() {
    }

    /**
     * The hops to play from here, in order, to finish the turn.
     *
     * @param remaining dice still to play
     * @param used      dice already played this turn
     * @param max       dice the turn must play in all
     */
    public static List<Hop> chooseTurn(BoardState board, Side side, int[] remaining, int used, int max,
                                       Random random) {
        List<TablaBotLine> lines = new ArrayList<>();
        collect(board, side, remaining, used, max, new ArrayList<>(), lines, new HashSet<>());
        if (lines.isEmpty()) {
            return List.of();
        }
        lines.sort(Comparator.comparingDouble(TablaBotLine::score).reversed());

        TablaBotLine best = lines.getFirst();
        if (lines.size() > 1 && random.nextDouble() < TablaBotConstants.SECOND_BEST_CHANCE) {
            List<TablaBotLine> close = lines.stream()
                    .limit(3)
                    .filter(line -> line.score() >= best.score() - TablaBotConstants.CLOSE_ENOUGH)
                    .toList();
            return close.get(random.nextInt(close.size())).hops();
        }
        return best.hops();
    }

    /**
     * Every complete way to play the dice, one per position it leaves: two
     * orders that end on the same board are the same move.
     */
    private static void collect(BoardState board, Side side, int[] remaining, int used, int max,
                                List<Hop> path, List<TablaBotLine> out, Set<String> seen) {
        if (used >= max || remaining.length == 0) {
            if (seen.add(board.encode())) {
                out.add(new TablaBotLine(List.copyOf(path), score(board, side)));
            }
            return;
        }
        for (Hop hop : BackgammonRules.legalTurnHops(board, side, remaining, used, max)) {
            path.add(hop);
            collect(BackgammonRules.apply(board, side, hop), side, Dice.without(remaining, hop.die()),
                    used + 1, max, path, out, seen);
            path.removeLast();
        }
    }

    /**
     * How good a position is for {@code side}, in rough pips. Seen from the
     * mover: their checkers run from 24 down to 1 and bear off below it; the
     * opponent's run the other way, so an opponent checker below one of ours
     * can reach it.
     */
    static double score(BoardState board, Side side) {
        Side other = side.opponent();
        MoverView me = MoverView.of(board, side);

        // The race: every pip ahead is worth one.
        double score = board.pipCount(other) - board.pipCount(side);

        // Checkers sent back, either way.
        score += 7.0 * me.opponentBar();
        score -= 7.0 * me.bar();

        int run = 0;
        for (int p = 1; p <= BoardState.POINTS; p++) {
            int here = me.at(p);
            if (here >= 2) {
                // A point made: a home point blocks the opponent coming in.
                score += p <= 6 ? 4.0 : p <= 12 ? 2.5 : 1.5;
                run++;
                // A row of points - a prime - is worth more than its points.
                if (run >= 2) {
                    score += 1.5 * run;
                }
                if (here > 5) {
                    score -= 0.5 * (here - 5);
                }
            } else {
                run = 0;
            }
            if (here == 1) {
                score -= blotRisk(me, p);
            }
        }
        return score;
    }

    /**
     * What a lone checker on {@code p} risks: how many of the opponent's
     * checkers could hit it next roll, weighed by how far it would be sent
     * back. Out of reach of everything, it risks nothing.
     */
    private static double blotRisk(MoverView me, int p) {
        double shots = 0;
        for (int q = Math.max(1, p - 12); q < p; q++) {
            if (me.at(q) < 0) {
                shots += p - q <= 6 ? 1.0 : 0.4;
            }
        }
        // A checker on the bar enters on our home points, 1 to 6.
        if (p <= 6 && me.opponentBar() > 0) {
            shots += 1.0;
        }
        if (shots == 0) {
            return 0;
        }
        double sentBack = 25 - p;
        return Math.min(shots, 3) * (2.0 + sentBack / 5.0);
    }
}
