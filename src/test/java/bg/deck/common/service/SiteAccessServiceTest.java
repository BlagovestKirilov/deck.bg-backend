package bg.deck.common.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Who may use the site while it is closed")
class SiteAccessServiceTest {

    private final MaintenanceGate gate = mock(MaintenanceGate.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final PlayingProvider santase = mock(PlayingProvider.class);
    private final PlayingProvider belot = mock(PlayingProvider.class);
    private final SiteAccessService access = new SiteAccessService(gate, accounts, List.of(santase, belot));

    @Test
    @DisplayName("open: everyone, signed in or not, anything")
    void openToEveryone() {
        when(gate.isClosed()).thenReturn(false);

        assertThat(access.letsIn(null, "GET", "/friends")).isTrue();
        assertThat(access.letsIn("petko91", "DELETE", "/user/delete-user")).isTrue();
    }

    @Test
    @DisplayName("closed: nobody signed out, and nothing of a profile, friends or a new game")
    void closedToEveryoneElse() {
        when(gate.isClosed()).thenReturn(true);

        assertThat(access.letsIn(null, "GET", "/user/profile")).isFalse();
        for (String path : List.of("/friends", "/friends/requests", "/user/confirm-email", "/user/delete-user",
                "/user/change-password", "/services", "/santase/search", "/admin/maintenance")) {
            assertThat(access.letsIn("petko91", "POST", path)).as(path).isFalse();
        }
    }

    @Test
    @DisplayName("closed: an admin gets the admin page, and nothing else")
    void adminGetsTheAdminPageOnly() {
        when(gate.isClosed()).thenReturn(true);
        when(accounts.isAdmin("boss")).thenReturn(true);

        assertThat(access.letsIn("boss", "PUT", "/admin/maintenance")).isTrue();
        assertThat(access.letsIn("boss", "GET", "/admin/players")).isTrue();
        assertThat(access.letsIn("boss", "POST", "/friends/requests")).isFalse();
        assertThat(access.letsIn("boss", "DELETE", "/user/delete-user")).isFalse();
        assertThat(access.letsIn("boss", "POST", "/santase/search")).isFalse();
    }

    @Test
    @DisplayName("closed: a player with a game going gets the games, to finish it, and nothing else")
    void playerInAGameGetsTheGame() {
        when(gate.isClosed()).thenReturn(true);
        when(belot.isPlaying("petko91")).thenReturn(true);

        assertThat(access.letsIn("petko91", "POST", "/belot/play")).isTrue();
        assertThat(access.letsIn("petko91", "POST", "/friends/requests")).isFalse();
        assertThat(access.letsIn("petko91", "GET", "/admin/maintenance")).isFalse();
    }

    @Test
    @DisplayName("closed: reading one's own profile is allowed, so a finished game can say the rank went up")
    void readingTheProfileAfterAGame() {
        when(gate.isClosed()).thenReturn(true);

        assertThat(access.letsIn("petko91", "GET", "/user/profile")).isTrue();
        assertThat(access.letsIn("petko91", "PUT", "/user/profile")).isFalse();
    }
}
