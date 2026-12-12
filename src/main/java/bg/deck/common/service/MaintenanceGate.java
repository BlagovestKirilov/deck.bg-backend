package bg.deck.common.service;

import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.MaintenanceException;
import bg.deck.common.model.MaintenanceStop;
import bg.deck.common.repository.MaintenanceStopRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Whether the site is closed for an update.
 *
 * <p>Closed by an admin ahead of a restart, so the server empties: games
 * already being played go on to their end, and nothing new begins. Kept in
 * the database ({@code maintenance_stop}, one row per closing, never deleted),
 * so it outlives the restart it was closed for, and so who closed and opened
 * the site, and when, is on record.
 *
 * <p>Asked on every request while closed, so the answer is held in memory and
 * read from the table again every {@link #REREAD} - a closing or opening made
 * by hand in the database counts within that, with no restart.
 *
 * <p>Depends on its table and nothing else, because every game's start asks
 * it (through {@link AvailabilityService}) and the games' counts are asked of
 * the games: the counting is {@link MaintenanceService}'s, which keeps the
 * graph acyclic.
 */
@RequiredArgsConstructor
@Service
public class MaintenanceGate {

    /** How long the answer read from the table is trusted. */
    static final Duration REREAD = Duration.ofSeconds(10);

    private final MaintenanceStopRepository repository;

    /** When the site was closed, or empty while open; null until first read. */
    private volatile Optional<Instant> closedAt;
    /** When {@link #closedAt} was read, in {@link System#nanoTime()}. */
    private volatile long readAt;

    /** When the site was closed, or empty while it is open. */
    public Optional<Instant> closedAt() {
        Optional<Instant> known = closedAt;
        if (known == null || System.nanoTime() - readAt > REREAD.toNanos()) {
            known = reread();
        }
        return known;
    }

    public boolean isClosed() {
        return closedAt().isPresent();
    }

    /** Refuses a new game while the site is closed. */
    public void requireOpen() {
        if (isClosed()) {
            throw new MaintenanceException();
        }
    }

    /** Refuses a sign-in, a registration or a password reset while the site is closed. */
    public void requireOpenForAccounts() {
        if (isClosed()) {
            throw new MaintenanceException(ExceptionConstants.SITE_CLOSED);
        }
    }

    /** Closes the site; closing it again keeps the first closing. */
    synchronized void close(String admin) {
        if (isClosed()) {
            return;
        }
        repository.save(new MaintenanceStop(admin));
        remember(Optional.of(Instant.now()));
    }

    /** Opens the site, ending every closing in force with this admin's name. */
    synchronized void open(String admin) {
        List<MaintenanceStop> active = repository.findByActiveTrue();
        Instant now = Instant.now();
        active.forEach(stop -> stop.end(admin, now));
        repository.saveAll(active);
        remember(Optional.empty());
    }

    private synchronized Optional<Instant> reread() {
        Optional<Instant> read = repository.findFirstByActiveTrueOrderByCreatedAtAsc()
                .map(stop -> Objects.requireNonNullElseGet(stop.getCreatedAt(), Instant::now));
        remember(read);
        return read;
    }

    private void remember(Optional<Instant> value) {
        closedAt = value;
        readAt = System.nanoTime();
    }
}
