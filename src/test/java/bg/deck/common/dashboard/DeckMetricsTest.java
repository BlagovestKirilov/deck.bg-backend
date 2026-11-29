package bg.deck.common.dashboard;

import bg.deck.common.service.FriendshipService;
import bg.deck.common.service.PresenceService;
import bg.deck.common.service.UserAccountService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("The dashboard's numbers")
class DeckMetricsTest {

    private final PresenceService presence = mock(PresenceService.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final FriendshipService friendships = mock(FriendshipService.class);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    @DisplayName("are read from the services, per game, and today starts at midnight in Sofia")
    void readFromTheServices() {
        when(presence.onlineCount()).thenReturn(7L);
        when(accounts.countAccounts()).thenReturn(25L);
        when(accounts.countRegisteredSince(any())).thenReturn(2L);
        when(accounts.countActiveSince(any())).thenReturn(11L);
        when(friendships.countFriendships()).thenReturn(4L);
        when(friendships.countRequestsSince(any())).thenReturn(3L);

        new DeckMetrics(presence, accounts, friendships, List.of(new Fixed("SANTASE"), new Fixed("TABLA")))
                .bindTo(registry);

        assertThat(gauge(DashboardConstants.METRIC_PLAYERS_ONLINE)).isEqualTo(7);
        assertThat(registry.get(DashboardConstants.METRIC_GAMES_IN_PROGRESS).tag("game", "TABLA").gauge().value()).isEqualTo(5);
        assertThat(registry.get(DashboardConstants.METRIC_GAMES_STARTED_TODAY).tags("game", "SANTASE", "friendly", "true")
                .gauge().value()).isEqualTo(1);
        assertThat(registry.get(DashboardConstants.METRIC_GAMES_STARTED_TODAY).tags("game", "SANTASE", "friendly", "false")
                .gauge().value()).isEqualTo(9);
        assertThat(gauge(DashboardConstants.METRIC_ACCOUNTS)).isEqualTo(25);
        assertThat(gauge(DashboardConstants.METRIC_ACCOUNTS_ACTIVE_TODAY)).isEqualTo(11);
        assertThat(gauge(DashboardConstants.METRIC_FRIEND_REQUESTS_TODAY)).isEqualTo(3);

        Instant midnight = DeckMetrics.startOfToday();
        assertThat(midnight.atZone(DashboardConstants.DAY_ZONE).toLocalTime().toSecondOfDay()).isZero();
        assertThat(midnight).isBeforeOrEqualTo(Instant.now());
    }

    private double gauge(String name) {
        return registry.get(name).gauge().value();
    }

    /** A game whose numbers are fixed, to tell the friendly count from the ranked one. */
    private record Fixed(String code) implements GameActivityProvider {
        public long searching() { return 2; }
        public long inProgress() { return 5; }
        public long startedSince(Instant since, boolean friendly) { return friendly ? 1 : 9; }
        public long finishedSince(Instant since) { return 8; }
    }
}
