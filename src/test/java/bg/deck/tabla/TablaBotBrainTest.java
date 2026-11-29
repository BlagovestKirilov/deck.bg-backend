package bg.deck.tabla;

import bg.deck.tabla.bot.TablaBotBrain;
import bg.deck.tabla.engine.BackgammonRules;
import bg.deck.tabla.engine.BoardState;
import bg.deck.tabla.engine.Dice;
import bg.deck.tabla.engine.Hop;
import bg.deck.tabla.enums.Side;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The computer's табла")
class TablaBotBrainTest {

    private static final int GAMES = 40;
    private static final int TURN_LIMIT = 600;

    @Test
    @DisplayName("plays only legal, complete turns, finishes every game, and beats random moves clearly")
    void legalCompleteAndBetterThanRandom() {
        Random random = new Random(20261129L);
        int botWins = 0;

        for (int game = 0; game < GAMES; game++) {
            // The computer plays white in half the games, black in the other half.
            Side bot = game % 2 == 0 ? Side.WHITE : Side.BLACK;
            BoardState board = BoardState.initial();
            Side toMove = Side.WHITE;
            Side winner = null;

            for (int turn = 0; turn < TURN_LIMIT && winner == null; turn++) {
                int[] dice = new Dice(1 + random.nextInt(6), 1 + random.nextInt(6)).values();
                int max = BackgammonRules.maxUsed(board, toMove, dice);
                board = toMove == bot
                        ? playChosen(board, toMove, dice, max, random)
                        : playRandom(board, toMove, dice, max, random);
                if (BackgammonRules.isFinished(board, toMove)) {
                    winner = toMove;
                }
                toMove = toMove.opponent();
            }

            assertThat(winner).as("game %d ends", game).isNotNull();
            if (winner == bot) {
                botWins++;
            }
        }

        assertThat(botWins).as("wins out of %d against random moves", GAMES).isGreaterThan(GAMES * 7 / 10);
    }

    /** The computer's choice, checked hop by hop against the rules as it is played. */
    private static BoardState playChosen(BoardState board, Side side, int[] dice, int max, Random random) {
        List<Hop> hops = TablaBotBrain.chooseTurn(board, side, dice, 0, max, random);
        assertThat(hops).as("plays every die it can").hasSize(max);
        int[] remaining = dice;
        for (int used = 0; used < hops.size(); used++) {
            Hop hop = hops.get(used);
            assertThat(BackgammonRules.legalTurnHops(board, side, remaining, used, max))
                    .as("hop %s is legal", hop).contains(hop);
            board = BackgammonRules.apply(board, side, hop);
            remaining = Dice.without(remaining, hop.die());
        }
        return board;
    }

    private static BoardState playRandom(BoardState board, Side side, int[] dice, int max, Random random) {
        int[] remaining = dice;
        for (int used = 0; used < max; used++) {
            List<Hop> legal = BackgammonRules.legalTurnHops(board, side, remaining, used, max);
            Hop hop = legal.get(random.nextInt(legal.size()));
            board = BackgammonRules.apply(board, side, hop);
            remaining = Dice.without(remaining, hop.die());
        }
        return board;
    }
}
