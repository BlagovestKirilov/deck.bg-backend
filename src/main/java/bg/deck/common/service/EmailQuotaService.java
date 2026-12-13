package bg.deck.common.service;

import bg.deck.common.exception.EmailLimitException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * How many emails one address has been sent lately: at most
 * {@link #MAX_EMAILS} in any {@link #WINDOW}, of every kind together -
 * confirmation, new password, deletion - and never two within {@link #GAP}.
 *
 * <p>Anyone can type an address into the forgotten-password form, so without
 * this a stranger could fill someone's inbox from deck.bg and wear out the
 * mail account's standing with the providers. Addresses are counted whether or
 * not an account has them: counting only real ones would say which are real.
 *
 * <p>Kept in memory, like {@link LoginAttemptService}: a restart forgets it,
 * there is one server, and the size is capped so made-up addresses cannot fill
 * the heap.
 */
@Service
public class EmailQuotaService {

    /** Emails one address may be sent in any {@link #WINDOW}. */
    static final int MAX_EMAILS = 3;
    static final Duration WINDOW = Duration.ofHours(24);
    /** The least time between two emails to one address. */
    static final Duration GAP = Duration.ofMinutes(1);
    private static final long MAX_TRACKED = 100_000;

    private final Clock clock;
    private final Cache<String, List<Instant>> sent = Caffeine.newBuilder()
            .expireAfterWrite(WINDOW)
            .maximumSize(MAX_TRACKED)
            .build();

    public EmailQuotaService() {
        this(Clock.systemUTC());
    }

    EmailQuotaService(Clock clock) {
        this.clock = clock;
    }

    /**
     * Counts one email to this address, or refuses it with the time the next
     * one may go.
     *
     * @throws EmailLimitException when the address has had its emails for now
     */
    public void take(String email) {
        EmailLimitException refused = countOrRefuse(email);
        if (refused != null) {
            throw refused;
        }
    }

    /** Counts one email to this address if it may have one; false if not. */
    public boolean tryTake(String email) {
        return countOrRefuse(email) == null;
    }

    /**
     * Null when counted. Else the refusal, with when the next may go: once
     * the oldest email in the window falls out of it, or, the day's emails
     * not yet spent, a minute after the last one.
     */
    private synchronized EmailLimitException countOrRefuse(String email) {
        String key = key(email);
        Instant now = clock.instant();
        Instant since = now.minus(WINDOW);
        List<Instant> recent = new ArrayList<>();
        List<Instant> before = sent.getIfPresent(key);
        if (before != null) {
            before.stream().filter(at -> at.isAfter(since)).forEach(recent::add);
        }
        if (recent.size() >= MAX_EMAILS) {
            return new EmailLimitException(recent.getFirst().plus(WINDOW), false);
        }
        if (!recent.isEmpty() && recent.getLast().plus(GAP).isAfter(now)) {
            return new EmailLimitException(recent.getLast().plus(GAP), true);
        }
        recent.add(now);
        sent.put(key, List.copyOf(recent));
        return null;
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
