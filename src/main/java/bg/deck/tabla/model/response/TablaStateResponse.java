package bg.deck.tabla.model.response;

import bg.deck.tabla.model.dto.HopDTO;
import bg.deck.tabla.model.dto.ComboHopDTO;
import bg.deck.tabla.model.dto.OpeningThrowDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

/**
 * A табла position as one player sees it.
 *
 * <p>{@code legalHops} is the important field: the server enumerates every legal
 * move, so the client never re-implements the rules and the two can never
 * disagree about "use both dice", the higher-die rule or bearing off. It is
 * naturally empty for the player who is not on turn.
 */
@Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TablaStateResponse(
        String gameId,
        String gameType,

        String firstPlayerUsername,
        String secondPlayerUsername,

        /** WHITE or BLACK — which side this recipient plays. */
        String mySide,

        /** 24 entries, canonical numbering; positive = WHITE checkers. */
        List<Integer> points,

        int myBar,
        int opponentBar,
        int myOff,
        int opponentOff,

        int myPipCount,
        int opponentPipCount,

        @JsonProperty("isOnTurn")
        boolean isOnTurn,

        Integer die1,
        Integer die2,
        List<Integer> remainingDice,

        int maxDiceUsable,
        int usedDiceCount,
        boolean mustConfirm,
        boolean noMovesAvailable,

        List<HopDTO> legalHops,
        /** Destinations reachable by playing both dice with one checker. */
        List<ComboHopDTO> comboHops,
        List<HopDTO> pendingHops,

        String winnerUsername,
        String surrenderPlayerUsername,
        /** SINGLE, GAMMON (марс) or BACKGAMMON (кокс). Display only. */
        String resultKind,

        int inactivityCount,
        Integer nextMoveTimeInSeconds,
        /**
         * The opponent's clock while they must act — their turn, or their die
         * still to throw in the opening: when it began and when it runs out.
         */
        Instant opponentTurnStartedAt,
        Instant opponentDeadline,

        /** Nobody has started yet: both players are throwing one die each. */
        boolean openingPhase,

        /**
         * Finished throws of the opening roll, ties included — during the opening,
         * and while the starter plays the opening dice. Null after that.
         */
        List<OpeningThrowDTO> openingThrows,

        /** This player's die of the opening throw in progress, once thrown. */
        Integer openingMine,

        /** The opponent's die of the opening throw in progress, once thrown. */
        Integer openingOpponent,

        /** The opponent is the computer: the board marks them. */
        boolean opponentBot,

        /** The game counts for nobody's rank: a challenge between friends, or practice against the computer. */
        boolean friendly,

        /** Published from move one so the dice can be verified afterwards. */
        String serverSeedHash,
        /** Revealed only once the game is finished. */
        String serverSeed,

        /**
         * The game waits for everyone to be at the table: their screens show
         * who is playing whom, and no clock runs until it starts.
         */
        boolean starting,
        /**
         * Who did not come to the table in time, which is why the game ended
         * before it began: those who came win, those who did not are given
         * nothing. Absent when everyone came.
         */
        List<String> noShow
) {
}
