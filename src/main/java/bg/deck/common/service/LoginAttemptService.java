package bg.deck.common.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * How many wrong passwords an account has been given lately, whoever gave
 * them.
 *
 * <p>The proxy already limits one address to a few sign-ins a minute. That
 * does nothing against a guessing run spread over many addresses, each well
 * under its limit: this counts by the account being guessed at instead.
 * After {@link #MAX_FAILURES} wrong passwords the account takes no sign-in at
 * all - right password or wrong - until {@link #LOCK} has passed since the
 * last wrong one.
 *
 * <p>Kept in memory: a restart forgets it, which costs a guesser's count and
 * nothing else, and there is one server. The size is capped, so a run over
 * made-up names cannot fill the heap. Names are counted whether or not an
 * account has them - counting only real ones would say which are real.
 */
@Service
public class LoginAttemptService {

    /** Wrong passwords in a row before the account stops taking sign-ins. */
    static final int MAX_FAILURES = 10;
    /** How long after the last wrong password it takes none. */
    static final Duration LOCK = Duration.ofMinutes(15);
    private static final long MAX_TRACKED = 100_000;

    private final Cache<String, AtomicInteger> failures = Caffeine.newBuilder()
            .expireAfterWrite(LOCK)
            .maximumSize(MAX_TRACKED)
            .build();

    /** Whether this account is taking no sign-ins for now. */
    public boolean isLocked(String username) {
        AtomicInteger count = failures.getIfPresent(key(username));
        return count != null && count.get() >= MAX_FAILURES;
    }

    /** One more wrong password for this account. */
    public void failed(String username) {
        String key = key(username);
        AtomicInteger count = failures.getIfPresent(key);
        int next = count == null ? 1 : count.get() + 1;
        // Written anew each time, so the wait is counted from the last wrong one.
        failures.put(key, new AtomicInteger(next));
    }

    /** The right password, or a password reset: the count starts over. */
    public void succeeded(String username) {
        failures.invalidate(key(username));
    }

    private static String key(String username) {
        return username == null ? "" : username.toLowerCase(Locale.ROOT);
    }
}
