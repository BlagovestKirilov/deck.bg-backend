package bg.deck.common.dashboard;

import lombok.experimental.UtilityClass;

import java.time.Duration;
import java.time.ZoneId;

/**
 * The Grafana dashboard's names and limits. Kept here rather than in
 * {@code Constants}: nothing outside the dashboard packages uses them, and
 * everything the dashboard alone needs lives together.
 */
@UtilityClass
public class DashboardConstants {

    /** The day "today" means on the dashboard: the players' day in Bulgaria, not UTC's. */
    public static final ZoneId DAY_ZONE = ZoneId.of("Europe/Sofia");
    /** A game with no move for this long is abandoned, not in progress, as far as the dashboard counts. */
    public static final Duration GAME_ABANDONED_AFTER = Duration.ofMinutes(30);

    // Metric names, as Micrometer spells them; Prometheus sees dots as underscores.
    public static final String METRIC_PLAYERS_ONLINE = "deck.players.online";
    public static final String METRIC_PLAYERS_SEARCHING = "deck.players.searching";
    public static final String METRIC_GAMES_IN_PROGRESS = "deck.games.in.progress";
    public static final String METRIC_GAMES_STARTED_TODAY = "deck.games.started.today";
    public static final String METRIC_GAMES_FINISHED_TODAY = "deck.games.finished.today";
    public static final String METRIC_ACCOUNTS = "deck.accounts";
    public static final String METRIC_ACCOUNTS_REGISTERED_TODAY = "deck.accounts.registered.today";
    public static final String METRIC_ACCOUNTS_ACTIVE_TODAY = "deck.accounts.active.today";
    public static final String METRIC_FRIENDSHIPS = "deck.friendships";
    public static final String METRIC_FRIEND_REQUESTS_TODAY = "deck.friend.requests.today";
    public static final String METRIC_CHALLENGES = "deck.challenges";
    public static final String METRIC_TAG_GAME = "game";
    public static final String METRIC_TAG_FRIENDLY = "friendly";
    public static final String METRIC_TAG_OUTCOME = "outcome";
    public static final String CHALLENGE_SENT = "sent";
    public static final String CHALLENGE_ACCEPTED = "accepted";
    public static final String CHALLENGE_DECLINED = "declined";
    public static final String CHALLENGE_CANCELLED = "cancelled";
    public static final String CHALLENGE_EXPIRED = "expired";
}
