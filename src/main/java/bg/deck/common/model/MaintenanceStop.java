package bg.deck.common.model;

import bg.deck.common.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Duration;
import java.time.Instant;

/**
 * One closing of the site for an update, kept for good: who closed it and
 * when ({@code createdAt}), and once it is over who opened it again, when, and
 * how long it was closed ({@code closedSeconds}).
 *
 * <p>The site is closed while a row is {@code active}. It outlives the restart
 * it was made for; an admin opens the site from the admin page, or by hand:
 * {@code UPDATE public.maintenance_stop SET active = false, opened_by = '...',
 * opened_at = now(), closed_seconds = EXTRACT(EPOCH FROM now() - created_at)
 * WHERE active} - the server sees it within seconds.
 */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "maintenance_stop")
public class MaintenanceStop extends BaseEntity {

    /** The admin who closed it. */
    @Column(name = "stopped_by", nullable = false)
    private String stoppedBy;

    /** True while the site is closed by this row. */
    @Column(name = "active", nullable = false)
    private boolean active;

    /** The admin who opened it again; null while it is closed. */
    @Column(name = "opened_by")
    private String openedBy;

    /** When it was opened again; null while it is closed. */
    @Column(name = "opened_at")
    private Instant openedAt;

    /** How long it was closed, in seconds; null while it is closed. */
    @Column(name = "closed_seconds")
    private Long closedSeconds;

    public MaintenanceStop(String stoppedBy) {
        this.stoppedBy = stoppedBy;
        this.active = true;
    }

    /** Ends this closing: the site is open again, by this admin, now. */
    public void end(String admin, Instant at) {
        this.active = false;
        this.openedBy = admin;
        this.openedAt = at;
        if (getCreatedAt() != null) {
            this.closedSeconds = Math.max(0, Duration.between(getCreatedAt(), at).toSeconds());
        }
    }
}
