package bg.deck.tabla.service;

import bg.deck.tabla.model.TablaGame;
import bg.deck.tabla.model.TablaSeat;
import bg.deck.common.constant.Constants;
import bg.deck.common.model.dto.AdminGameRecord;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.util.Elo;
import bg.deck.common.util.RankLadder;
import bg.deck.tabla.model.TablaPlayerStats;
import bg.deck.tabla.repository.TablaPlayerStatsRepository;
import bg.deck.common.constant.RankingConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What табла remembers about a player: the only class that speaks to
 * {@link TablaPlayerStatsRepository}.
 *
 * <p>A record is made the first time a player finishes a game, not when they
 * register: until then the profile shows a fresh one. A player is in one табла
 * game at a time, so two results for the same record never arrive at once.
 */
@RequiredArgsConstructor
@Service
public class TablaStatsService {

    private final TablaPlayerStatsRepository tablaPlayerStatsRepository;

    /** This player's record, as the profile shows it. Writes nothing. */
    @Transactional(readOnly = true)
    public GameStatsDTO view(String username) {
        TablaPlayerStats stats = tablaPlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new TablaPlayerStats(username));
        return new GameStatsDTO(stats.getWins(), stats.getLosses(), stats.getRank().name(),
                RankLadder.placementGamesRemaining(stats.totalGames()));
    }

    /** This player's record for the admin page, rating included. Writes nothing. */
    @Transactional(readOnly = true)
    public AdminGameRecord adminRecord(String username) {
        return tablaPlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new TablaPlayerStats(username))
                .adminRecord();
    }

    /**
     * Writes a finished game into both players' records. A seat whose account
     * has since been deleted has no record to write; the other is still
     * settled.
     */
    @Transactional
    public void record(TablaGame game) {
        // A game between friends, from a challenge, counts for neither.
        if (game.isFriendly()) {
            return;
        }
        TablaSeat winner = game.getWinner();
        TablaSeat loser = game.getOpponent(winner);
        // Against the computer: only the person's record moves, against the
        // fixed rating the computer counts as. It keeps no record of its own.
        if (winner.isBot() || loser.isBot()) {
            TablaSeat person = winner.isBot() ? loser : winner;
            TablaPlayerStats mine = recordOf(person);
            if (mine != null) {
                Elo.settleAgainst(mine, RankingConstants.BOT_RATING, person.equals(winner));
                tablaPlayerStatsRepository.save(mine);
            }
            return;
        }
        TablaPlayerStats won = recordOf(winner);
        TablaPlayerStats lost = recordOf(loser);
        Elo.settle(won, lost);
        if (won != null) {
            tablaPlayerStatsRepository.save(won);
        }
        if (lost != null) {
            tablaPlayerStatsRepository.save(lost);
        }
    }

    /**
     * A game the loser never came to: the winner is given the win, rated
     * against the rating of whoever did not come, and the one who did not
     * come is given nothing - no loss, no change. Nothing for a friendly game
     * or one against the computer.
     */
    @Transactional
    public void recordNoShow(TablaGame game) {
        TablaSeat winner = game.getWinner();
        TablaSeat absent = game.getOpponent(winner);
        if (game.isFriendly() || winner.isBot() || absent.isBot()) {
            return;
        }
        TablaPlayerStats won = recordOf(winner);
        if (won == null) {
            return;
        }
        TablaPlayerStats theirs = recordOf(absent);
        int theirRating = theirs == null ? TablaPlayerStats.STARTING_RATING : theirs.getRating();
        Elo.settleAgainst(won, theirRating, true);
        tablaPlayerStatsRepository.save(won);
    }

    /** Forgets a deleted account's record. */
    @Transactional
    public boolean forget(String username) {
        return tablaPlayerStatsRepository.findByUsername(username)
                .map(stats -> {
                    tablaPlayerStatsRepository.delete(stats);
                    return true;
                })
                .orElse(false);
    }

    private TablaPlayerStats recordOf(TablaSeat seat) {
        if (seat == null || seat.isBot() || Constants.DELETED_PLAYER.equals(seat.getUsername())) {
            return null;
        }
        String username = seat.getUsername();
        return tablaPlayerStatsRepository.findByUsername(username)
                .orElseGet(() -> new TablaPlayerStats(username));
    }
}
