package bg.deck.common.model;

import bg.deck.common.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One game a guest played against the computer: started when it was
 * ({@code createdAt}), finished when it was over - played out, given up or
 * timed out - and still open if it never was. Counted, never shown.
 */
@Getter
@NoArgsConstructor
@Entity
@Table(name = "guest_game")
public class GuestGame extends BaseEntity {

    @Column(nullable = false, length = 20)
    private String username;

    /** The game's code, as the catalogue spells it: BELOT, SANTASE, TABLA. */
    @Column(nullable = false, length = 20)
    private String game;

    @Column(name = "finished_at")
    private Instant finishedAt;

    public GuestGame(String username, String game) {
        this.username = username;
        this.game = game;
    }

    public void finish(Instant at) {
        this.finishedAt = at;
    }
}
