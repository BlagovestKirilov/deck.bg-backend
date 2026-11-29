package bg.deck.common.dashboard;

import bg.deck.common.enums.FriendEventType;
import bg.deck.common.model.event.ChallengeEvent;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Challenges for the dashboard, counted by how they went. They live in memory
 * only, so they are counted as they happen rather than read back, and the
 * count starts over on a restart, which Prometheus's increase() allows for.
 * Every outcome is there from the start, at zero, so the dashboard shows 0
 * rather than nothing until the first one.
 */
@Component
public class ChallengeMetrics {

    private final Map<FriendEventType, Counter> counters = new EnumMap<>(FriendEventType.class);

    public ChallengeMetrics(MeterRegistry registry) {
        counters.put(FriendEventType.CHALLENGE, counter(registry, DashboardConstants.CHALLENGE_SENT));
        counters.put(FriendEventType.GAME_STARTED, counter(registry, DashboardConstants.CHALLENGE_ACCEPTED));
        counters.put(FriendEventType.CHALLENGE_DECLINED, counter(registry, DashboardConstants.CHALLENGE_DECLINED));
        counters.put(FriendEventType.CHALLENGE_CANCELLED, counter(registry, DashboardConstants.CHALLENGE_CANCELLED));
        counters.put(FriendEventType.CHALLENGE_EXPIRED, counter(registry, DashboardConstants.CHALLENGE_EXPIRED));
    }

    @EventListener
    public void onChallenge(ChallengeEvent event) {
        Counter counter = counters.get(event.type());
        if (counter != null) {
            counter.increment();
        }
    }

    private static Counter counter(MeterRegistry registry, String outcome) {
        return Counter.builder(DashboardConstants.METRIC_CHALLENGES)
                .tag(DashboardConstants.METRIC_TAG_OUTCOME, outcome)
                .description("Challenges, by how they went")
                .register(registry);
    }
}
