package bg.deck.common.dashboard;

import bg.deck.common.enums.FriendEventType;
import bg.deck.common.model.event.ChallengeEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("The dashboard's challenge counts")
class ChallengeMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final ChallengeMetrics metrics = new ChallengeMetrics(registry);

    @Test
    @DisplayName("start at zero for every outcome, and count each as it happens")
    void countEachOutcome() {
        assertThat(registry.get(DashboardConstants.METRIC_CHALLENGES).counters()).hasSize(5)
                .allSatisfy(counter -> assertThat(counter.count()).isZero());

        metrics.onChallenge(new ChallengeEvent(FriendEventType.CHALLENGE));
        metrics.onChallenge(new ChallengeEvent(FriendEventType.CHALLENGE));
        metrics.onChallenge(new ChallengeEvent(FriendEventType.GAME_STARTED));
        // Not a challenge's step: ignored.
        metrics.onChallenge(new ChallengeEvent(FriendEventType.PRESENCE));

        assertThat(count(DashboardConstants.CHALLENGE_SENT)).isEqualTo(2);
        assertThat(count(DashboardConstants.CHALLENGE_ACCEPTED)).isEqualTo(1);
        assertThat(count(DashboardConstants.CHALLENGE_EXPIRED)).isZero();
    }

    private double count(String outcome) {
        return registry.get(DashboardConstants.METRIC_CHALLENGES)
                .tag(DashboardConstants.METRIC_TAG_OUTCOME, outcome).counter().count();
    }
}
