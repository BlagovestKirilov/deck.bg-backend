package bg.deck.santase.bot;

import bg.deck.common.exception.BadRequestException;
import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.WebSocketService;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.service.SantaseDealService;
import bg.deck.santase.service.SantaseSeatService;
import bg.deck.santase.service.SantaseService;
import bg.deck.santase.service.SantaseTableService;
import bg.deck.santase.service.SantaseTurnTimer;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

/**
 * A сантасе game against the computer, in two kinds.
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
 * computer, and leads the first deal. From there it is an ordinary сантасе
 * game, and {@link SantaseBotPlayer} plays the computer's seat.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class SantaseBotGames {

    private final SantaseService santaseService;
    private final SantaseTableService santaseTableService;
    private final SantaseSeatService santaseSeatService;
    private final SantaseDealService santaseDealService;
    private final SantaseTurnTimer santaseTurnTimer;
    private final AvailabilityService availabilityService;
    private final WebSocketService webSocketService;

    public void start(String username, boolean ranked) {
        availabilityService.requireAvailable(SantaseService.SANTASE, username);
        if (ranked && santaseService.searchingFor(username)
                .filter(waited -> waited.toSeconds() >= SantaseBotConstants.RANKED_AFTER_SECONDS)
                .isEmpty()) {
            throw new BadRequestException(SantaseBotConstants.RANKED_TOO_SOON);
        }
        santaseService.cancelSearchGame(username);
        // Already at a game: they are sent back to it, as a search does.
        if (!santaseTableService.checkIfUserExistsAndIsAvailable(username)) {
            return;
        }

        SantaseSeat player = santaseSeatService.newSeatFor(username);
        SantaseSeat computer = santaseSeatService.newBotSeat(SantaseBotConstants.anyName());
        SantaseGame game = santaseDealService.startGame(player, computer, !ranked);
        log.info("Сантасе against the computer, {}: {} ({})", ranked ? "ranked" : "practice", username, game.getId());

        webSocketService.notifyGameSearch(username, SantaseService.SANTASE, SearchGameResponse.started(game.getId()));
        santaseTurnTimer.update(game);
    }
}
