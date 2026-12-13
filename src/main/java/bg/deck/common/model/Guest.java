package bg.deck.common.model;

import bg.deck.common.enums.Language;
import bg.deck.common.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * A visitor playing the computer without an account.
 *
 * <p>Not a {@link User}: no email, no password, no rank, no friends. The name
 * is made here ({@code Гост1234}) and is Cyrillic, which no username can be,
 * so a guest can never be taken for a person with an account. Kept for good,
 * so how many guests came stays countable; the games they played are in
 * {@link GuestGame}.
 */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "guest")
public class Guest extends BaseEntity {

    @Column(nullable = false, unique = true, length = 20)
    private String username;

    /** The language the page was in when the guest started. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 2)
    private Language language = Language.BG;

    /** The last token refresh: how long a guest kept playing. */
    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    public Guest(String username, Language language) {
        this.username = username;
        this.language = language == null ? Language.BG : language;
    }

    public void seen(Instant at) {
        this.lastSeenAt = at;
    }
}
