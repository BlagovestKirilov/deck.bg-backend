package bg.deck.common.dashboard;

import bg.deck.common.service.FriendshipService;
import bg.deck.common.service.PresenceService;
import bg.deck.common.service.UserAccountService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * deck.bg's own numbers, published at /actuator/prometheus for the Grafana
 * dashboard: who is here, what is being played, what happened today.
 *
 * <p>Every one is a gauge read when Grafana scrapes, about once a minute, so
 * nothing is counted in between and nothing is lost on a restart: the
 * database and the services already hold the truth. "Today" starts at
 * midnight in Sofia ({@link DashboardConstants#DAY_ZONE}). Challenges are the
 * exception — they live only in memory — and are counted as they happen, by
 * {@link ChallengeMetrics}.
 */
@RequiredArgsConstructor
@Component
public class DeckMetrics implements MeterBinder {

    private final PresenceService presenceService;
    private final UserAccountService userAccountService;
    private final FriendshipService friendshipService;
    private final List<GameActivityProvider> games;

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(DashboardConstants.METRIC_PLAYERS_ONLINE, presenceService::onlineCount)
                .description("Players with a screen open now").register(registry);

        for (GameActivityProvider game : games) {
            Tags tags = Tags.of(DashboardConstants.METRIC_TAG_GAME, game.code());
            Gauge.builder(DashboardConstants.METRIC_PLAYERS_SEARCHING, game::searching).tags(tags)
                    .description("Players waiting for an opponent or a table").register(registry);
            Gauge.builder(DashboardConstants.METRIC_GAMES_IN_PROGRESS, game::inProgress).tags(tags)
                    .description("Games being played now").register(registry);
            Gauge.builder(DashboardConstants.METRIC_GAMES_STARTED_TODAY, () -> game.startedSince(startOfToday(), false))
                    .tags(tags.and(DashboardConstants.METRIC_TAG_FRIENDLY, "false"))
                    .description("Games started today").register(registry);
            Gauge.builder(DashboardConstants.METRIC_GAMES_STARTED_TODAY, () -> game.startedSince(startOfToday(), true))
                    .tags(tags.and(DashboardConstants.METRIC_TAG_FRIENDLY, "true"))
                    .description("Games started today").register(registry);
            Gauge.builder(DashboardConstants.METRIC_GAMES_FINISHED_TODAY, () -> game.finishedSince(startOfToday()))
                    .tags(tags).description("Games finished today").register(registry);
        }

        Gauge.builder(DashboardConstants.METRIC_ACCOUNTS, userAccountService::countAccounts)
                .description("Accounts").register(registry);
        Gauge.builder(DashboardConstants.METRIC_ACCOUNTS_REGISTERED_TODAY,
                        () -> userAccountService.countRegisteredSince(startOfToday()))
                .description("Accounts made today").register(registry);
        Gauge.builder(DashboardConstants.METRIC_ACCOUNTS_ACTIVE_TODAY,
                        () -> userAccountService.countActiveSince(startOfToday()))
                .description("Accounts that signed in or refreshed a session today").register(registry);
        Gauge.builder(DashboardConstants.METRIC_FRIENDSHIPS, friendshipService::countFriendships)
                .description("Friendships").register(registry);
        Gauge.builder(DashboardConstants.METRIC_FRIEND_REQUESTS_TODAY,
                        () -> friendshipService.countRequestsSince(startOfToday()))
                .description("Friend requests made today").register(registry);
    }

    /** Midnight today, in Sofia. */
    static Instant startOfToday() {
        return LocalDate.now(DashboardConstants.DAY_ZONE).atStartOfDay(DashboardConstants.DAY_ZONE).toInstant();
    }
}
