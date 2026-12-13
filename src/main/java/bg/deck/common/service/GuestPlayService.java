package bg.deck.common.service;

import bg.deck.common.model.GuestGame;
import bg.deck.common.model.event.PlayingChanged;
import bg.deck.common.repository.GuestGameRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Counts the games guests play: one {@link GuestGame} when a guest sits down
 * to one, finished when it is over. The only place {@link GuestGameRepository}
 * is spoken to.
 *
 * <p>Every game already says when its players sat down or got up
 * ({@link PlayingChanged}), and which game a player is at
 * ({@link PlayingProvider}), so counting needs nothing from any game and
 * {@code common} still knows none of them.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class GuestPlayService {

    private final GuestGameRepository guestGameRepository;
    private final GuestService guestService;
    private final List<PlayingProvider> games;

    /**
     * After the change is saved, so whether the guest is still at a table is
     * read as it now stands. Never thrown out of: a count must not stop a game.
     */
    @TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onPlayingChanged(PlayingChanged event) {
        for (String username : event.usernames()) {
            if (!GuestService.isGuestName(username)) {
                continue;
            }
            try {
                count(username);
            } catch (RuntimeException e) {
                log.warn("Could not count guest {}'s game", username, e);
            }
        }
    }

    private void count(String username) {
        if (!guestService.exists(username)) {
            return;
        }
        Optional<String> playing = games.stream()
                .filter(game -> game.isPlaying(username))
                .map(PlayingProvider::code)
                .findFirst();
        List<GuestGame> open = guestGameRepository.findByUsernameAndFinishedAtIsNull(username);
        Instant now = Instant.now();

        // Over whatever was open that is not the game going now.
        for (GuestGame game : open) {
            if (playing.isEmpty() || !playing.get().equals(game.getGame())) {
                game.finish(now);
                guestGameRepository.save(game);
                log.info("Guest {} finished a game of {}", username, game.getGame());
            }
        }
        playing.filter(code -> open.stream().noneMatch(game -> game.getGame().equals(code)))
                .ifPresent(code -> {
                    guestGameRepository.save(new GuestGame(username, code));
                    log.info("Guest {} started a game of {}", username, code);
                });
    }

    /** This guest's games, for the tests and anyone counting by hand. */
    @Transactional(readOnly = true)
    public List<GuestGame> gamesOf(String username) {
        return guestGameRepository.findByUsername(username);
    }
}
