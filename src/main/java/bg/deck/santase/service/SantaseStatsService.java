package bg.deck.santase.service;

import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.common.constant.Constants;
import bg.deck.common.constant.RankingConstants;
import bg.deck.common.model.dto.AdminGameRecord;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.util.Elo;
import bg.deck.common.util.RankLadder;
import bg.deck.santase.model.SantasePlayerStats;
import bg.deck.santase.repository.SantasePlayerStatsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What santase remembers about a player: the only class that speaks to
 * {@link SantasePlayerStatsRepository}.
 *
 * <p>A record is made the first time a player finishes a game, not when they
 * register: until then the profile shows a fresh one. A player is in one
 * santase game at a time, so two results for the same record never arrive at
 * once.
 */
@RequiredArgsConstructor
@Service
public class SantaseStatsService {

    private final SantasePlayerStatsRepository santasePlayerStatsRepository;

    /** This player's record, as the profile shows it. Writes nothing. */
    @Transactional(readOnly = true)
    public GameStatsDTO view(String username) {
        SantasePlayerStats stats = santasePlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new SantasePlayerStats(username));
        return new GameStatsDTO(stats.getWins(), stats.getLosses(), stats.getRank().name(),
                RankLadder.placementGamesRemaining(stats.totalGames()));
    }

    /** This player's record for the admin page, rating included. Writes nothing. */
    @Transactional(readOnly = true)
    public AdminGameRecord adminRecord(String username) {
        return santasePlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new SantasePlayerStats(username))
                .adminRecord();
    }

    /**
     * Writes a finished game into both players' records. A seat whose account
     * has since been deleted has no record to write; the other is still
     * settled.
     */
    @Transactional
    public void record(SantaseGame game) {
        // A game between friends, from a challenge, counts for neither.
        if (game.isFriendly()) {
            return;
        }
        SantaseSeat winner = game.getWinner();
        SantaseSeat loser = game.getOpponent(winner);
        // Against the computer: only the person's record moves, against the
        // fixed rating the computer counts as. It keeps no record of its own.
        if (winner.isBot() || loser.isBot()) {
            SantaseSeat person = winner.isBot() ? loser : winner;
            SantasePlayerStats mine = recordOf(person);
            if (mine != null) {
                Elo.settleAgainst(mine, RankingConstants.BOT_RATING, person.equals(winner));
                santasePlayerStatsRepository.save(mine);
            }
            return;
        }
        SantasePlayerStats won = recordOf(winner);
        SantasePlayerStats lost = recordOf(loser);
        Elo.settle(won, lost);
        if (won != null) {
            santasePlayerStatsRepository.save(won);
        }
        if (lost != null) {
            santasePlayerStatsRepository.save(lost);
        }
    }

    /**
     * A game the loser never came to: the winner is given the win, rated
     * against the rating of whoever did not come, and the one who did not
     * come is given nothing - no loss, no change. Nothing for a friendly game
     * or one against the computer.
     */
    @Transactional
    public void recordNoShow(SantaseGame game) {
        SantaseSeat winner = game.getWinner();
        SantaseSeat absent = game.getOpponent(winner);
        if (game.isFriendly() || winner.isBot() || absent.isBot()) {
            return;
        }
        SantasePlayerStats won = recordOf(winner);
        if (won == null) {
            return;
        }
        SantasePlayerStats theirs = recordOf(absent);
        int theirRating = theirs == null ? SantasePlayerStats.STARTING_RATING : theirs.getRating();
        Elo.settleAgainst(won, theirRating, true);
        santasePlayerStatsRepository.save(won);
    }

    /** Forgets a deleted account's record. */
    @Transactional
    public boolean forget(String username) {
        return santasePlayerStatsRepository.findByUsername(username)
                .map(stats -> {
                    santasePlayerStatsRepository.delete(stats);
                    return true;
                })
                .orElse(false);
    }

    private SantasePlayerStats recordOf(SantaseSeat seat) {
        if (seat == null || seat.isBot() || Constants.DELETED_PLAYER.equals(seat.getUsername())) {
            return null;
        }
        String username = seat.getUsername();
        return santasePlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new SantasePlayerStats(username));
    }
}
