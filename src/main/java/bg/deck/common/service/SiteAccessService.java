package bg.deck.common.service;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * What may be asked of the server while the site is closed for an update.
 *
 * <p>Nothing, with three narrow exceptions:
 * <ul>
 *   <li>an admin, for the admin page alone ({@code /admin/**}) - where the
 *       site is opened again; not the profile, friends or anything else;</li>
 *   <li>a player who still has a game going, for the games' own endpoints -
 *       closing the site is meant to let those finish, not to cut them off;</li>
 *   <li>anyone signed in, to read their own profile - the game screen reads it
 *       once the game is over to say whether the player went up a rank, and
 *       by then the game is no longer going.</li>
 * </ul>
 * Everything else - a profile change, an e-mail confirmation, deleting the
 * account, friends, a new game - waits until the site opens.
 *
 * <p>Asked by {@link bg.deck.common.security.MaintenanceFilter} on every
 * request while the site is closed.
 */
@RequiredArgsConstructor
@Service
public class SiteAccessService {

    private static final String ADMIN = "/admin";
    private static final List<String> GAMES = List.of("/santase/", "/tabla/", "/belot/");
    private static final String PROFILE = "/user/profile";

    private final MaintenanceGate gate;
    private final UserAccountService userAccountService;
    private final List<PlayingProvider> games;

    public boolean isClosed() {
        return gate.isClosed();
    }

    /**
     * True when this caller may make this request now.
     *
     * @param username who asks; {@code null} is nobody signed in
     * @param method   the HTTP method
     * @param path     the servlet path, as {@code /friends/requests}
     */
    public boolean letsIn(@Nullable String username, String method, String path) {
        if (!gate.isClosed()) return true;
        if (username == null) return false;
        if (PROFILE.equals(path) && "GET".equals(method)) return true;
        if (path.equals(ADMIN) || path.startsWith(ADMIN + "/")) return userAccountService.isAdmin(username);
        if (GAMES.stream().anyMatch(path::startsWith)) {
            return games.stream().anyMatch(game -> game.isPlaying(username));
        }
        return false;
    }
}
