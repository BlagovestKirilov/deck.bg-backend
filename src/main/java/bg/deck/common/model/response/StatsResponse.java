package bg.deck.common.model.response;

import bg.deck.common.model.dto.GameStatsDTO;

import java.util.Map;

/**
 * The player's record at every game, for the statistics page: one entry per
 * game, keyed by its code (SANTASE, TABLA, BELOT). The client shows the games
 * it is offering.
 */
public record StatsResponse(Map<String, GameStatsDTO> stats) {
}
