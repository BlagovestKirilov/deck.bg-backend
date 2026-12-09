package bg.deck.tabla.bot;

import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.WebSocketService;
import bg.deck.tabla.model.TablaGame;
import bg.deck.tabla.model.TablaSeat;
import bg.deck.tabla.service.TablaSeatService;
import bg.deck.tabla.service.TablaService;
import bg.deck.tabla.service.TablaTurnTimer;
import bg.deck.tabla.service.TablaUtilService;
import bg.deck.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

/**
 * A game against the computer, in two kinds.
 *
 * <ul>
 *   <li>Practice, asked for from the start: it counts for nothing - it is
 *       started as a friendly game.</li>
 *   <li>Ranked, offered to a player who has searched for a while and nobody
 *       came: it counts for the player's rank, against the fixed rating the
 *       computer counts as. Only after a real wait - checked here, not taken
 *       from the screen - so it is not a way round finding a person.</li>
 * </ul>
 *
 * <p>Either way the player leaves the search queue and sits down opposite the
 * computer. From there it is an ordinary табла game, and
 * {@link TablaBotPlayer} plays the computer's seat.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class TablaBotGames {

    private final TablaService tablaService;
    private final TablaUtilService tablaUtilService;
    private final TablaSeatService tablaSeatService;
    private final TablaTurnTimer tablaTurnTimer;
    private final AvailabilityService availabilityService;
    private final WebSocketService webSocketService;

    public void start(String username, boolean ranked) {
        availabilityService.requireAvailable(TablaService.TABLA, username);
        if (ranked && tablaService.searchingFor(username)
                .filter(waited -> waited.toSeconds() >= TablaBotConstants.RANKED_AFTER_SECONDS)
                .isEmpty()) {
            throw new BadRequestException(TablaBotConstants.RANKED_TOO_SOON);
        }
        tablaService.cancelSearch(username);
        // Already at a game: they are sent back to it, as a search does.
        if (!tablaUtilService.checkIfUserExistsAndIsAvailable(username)) {
            return;
        }

        TablaSeat player = tablaSeatService.newSeatFor(username);
        TablaSeat computer = tablaSeatService.newBotSeat(TablaBotConstants.anyName());
        TablaGame game = tablaUtilService.startGame(player, computer, !ranked);
        log.info("Табла against the computer, {}: {} ({})", ranked ? "ranked" : "practice", username, game.getId());

        webSocketService.notifyGameSearch(username, TablaService.TABLA, SearchGameResponse.started(game.getId()));
        // Once the player is at the table, setting the clock announces the
        // turn, and the computer throws its die of the opening.
        tablaTurnTimer.start(game);
    }
}
