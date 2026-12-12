package bg.deck.common.model.response;

import bg.deck.common.model.dto.MaintenanceGameCount;

import java.time.Instant;
import java.util.List;

/**
 * Whether new games are stopped, since when, and what is still going on.
 *
 * @param stopped   true while no new game may start
 * @param since     when they were stopped; null while they may start
 * @param playing   games still being played, every game together
 * @param searching players still waiting for an opponent
 * @param games     the same numbers, per game
 */
public record MaintenanceStatus(boolean stopped, Instant since, long playing, long searching,
                                List<MaintenanceGameCount> games) {

    public MaintenanceStatus {
        games = List.copyOf(games);
    }
}
