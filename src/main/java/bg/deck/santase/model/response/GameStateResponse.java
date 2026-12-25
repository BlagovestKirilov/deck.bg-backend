package bg.deck.santase.model.response;

import bg.deck.santase.model.dto.CardDTO;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

@Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GameStateResponse(
        String gameId,
        List<CardDTO> deck,
        CardDTO trumpCard,
        CardDTO playedCard,
        CardDTO opponentPlayedCard,
        int opponentPlayerCardsCount,
        int remainingCardsCount,
        String firstPlayerUsername,
        int firstPlayerResult,
        String secondPlayerUsername,
        int secondPlayerResult,
        /** The tricks each has taken in this deal: how many, never what is in them - keeping count is the player's. */
        int firstPlayerTricks,
        int secondPlayerTricks,
        @JsonProperty("isOnTurn")
        boolean isOnTurn,
        @JsonProperty("isClosed")
        boolean isClosed,
        String winnerUsername,
        String trickWinnerUsername,
        /**
         * Who takes the trick whose two cards are on the table — sent with
         * those two cards, before the trick is taken. Not trickWinnerUsername,
         * which is the deal's winner and opens its result.
         */
        String trickTakenBy,
        String surrenderPlayerUsername,
        int trickFirstPlayerScore,
        int trickSecondPlayerScore,
        Integer bonus,
        Integer opponentPlayerBonus,
        int inactivityCount,
        Integer nextMoveTimeInSeconds,
        /**
         * The opponent's turn, while it is theirs: when it began and when it
         * runs out, so the waiting player can watch it burn down. Moments
         * rather than seconds, so a reload shows the same bar.
         */
        Instant opponentTurnStartedAt,
        Instant opponentDeadline,
        /** The opponent is the computer: marked at the table. */
        boolean opponentBot,
        /** The game counts for nobody's rank: a challenge between friends, or practice against the computer. */
        boolean friendly,
        /**
         * The deal's deck waits to be cut by the player on turn, who leads it;
         * the other dealt it. Nothing may be played until it is.
         */
        boolean awaitingCut,
        /** Where it was cut, once it is: every screen shows the same cut. */
        Integer cutAt,
        /** Which deal of the game this is, from 1. */
        int dealNumber,
        /**
         * The cutter's clock, while the deck waits to be cut: both screens show
         * it burning down, and the server cuts when it runs out.
         */
        Instant cutStartedAt,
        Instant cutDeadline,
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
