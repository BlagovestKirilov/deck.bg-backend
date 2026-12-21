package bg.deck.belot.model.response;

import bg.deck.belot.engine.Card;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Team;
import bg.deck.belot.enums.BelotDealStatus;
import bg.deck.belot.enums.BelotForfeit;
import bg.deck.belot.enums.BelotGameStatus;

import java.util.List;
import java.util.UUID;

/**
 * The table as one player sees it — and nothing they may not see.
 *
 * <p>A separate one of these is built for every seat. {@code yourHand} is the
 * only private thing in it, and it is the reason the view is per seat rather
 * than one state broadcast to the table: a hand that reaches the wrong client
 * has been leaked no matter what the client then does with it.
 *
 * @param gameId          the table
 * @param status          waiting for players, playing, or over
 * @param winnerTeam      who took the game, once one has been taken
 * @param forfeit         how the game ended early, if it did: given up, or
 *                        left to run out; null for a game played to its end
 * @param forfeitedBy     whose doing that was
 * @param serverSeedHash  committed before the first card; the seed follows at the end
 * @param seats           who is sitting where
 * @param yourSeat        where the player being sent this is sitting
 * @param dealNumber      which hand, counted from one; null before the first
 * @param dealerSeat      who dealt it
 * @param dealStatus      bidding, playing, thrown in or finished
 * @param yourHand        this player's cards: five during the bidding, eight after
 * @param bidding         the bidding, or null once a hand is being played
 * @param play            the hand being played, or null while it is being bid for
 * @param turn            who the table is waiting for, and until when
 * @param declarations    what the table announced this deal, once the first
 *                        trick is complete; null before that
 * @param sheet           every hand counted so far, oldest first
 * @param lastTrick       the last trick of the newest hand on the sheet, or
 *                        null if that hand was not played out. The card that
 *                        finishes a hand also deals the next one, so the
 *                        table never sees that trick in {@code play}; this is
 *                        how it gets to see the last card fall
 * @param cutAt           where the hand being bid for was cut; null while
 *                        it is waiting to be cut, and nobody may bid
 * @param northSouthScore the score sheet
 * @param eastWestScore   the score sheet
 * @param hangingPoints   points from a level deal, waiting on the next one
 */
public record BelotStateResponse(
        UUID gameId,
        BelotGameStatus status,
        Team winnerTeam,
        BelotForfeit forfeit,
        String forfeitedBy,
        String serverSeedHash,
        List<BelotSeatView> seats,
        Seat yourSeat,
        Integer dealNumber,
        Seat dealerSeat,
        BelotDealStatus dealStatus,
        List<Card> yourHand,
        BelotBiddingView bidding,
        BelotPlayView play,
        BelotTurnView turn,
        BelotDeclarationsView declarations,
        List<BelotDealRow> sheet,
        BelotTrickView lastTrick,
        Integer cutAt,
        int northSouthScore,
        int eastWestScore,
        int hangingPoints,
        /** A private table of friends, or practice with three computers: it moves no rating. */
        boolean friendly,
        /**
         * The table waits for everyone at it: their screens show who sits
         * where, and no clock runs until it starts.
         */
        boolean starting,
        /**
         * Who did not come to the table in time, which is why the game ended
         * before it began: those who came win, those who did not are given
         * nothing. Absent when everyone came.
         */
        List<String> noShow
) {

    public BelotStateResponse {
        seats = List.copyOf(seats);
        sheet = List.copyOf(sheet);
        yourHand = List.copyOf(yourHand);
    }
}
