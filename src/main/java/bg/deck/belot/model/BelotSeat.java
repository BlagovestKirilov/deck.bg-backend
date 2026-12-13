package bg.deck.belot.model;

import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Team;
import bg.deck.common.model.base.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One place at a table, and who is in it.
 *
 * <p>The player is named, not referenced: the username is what the token
 * carries, and belot points at nothing in another schema.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(schema = "belot", name = "seat")
public class BelotSeat extends BaseEntity {

    @ManyToOne
    @JoinColumn(name = "game_id", nullable = false)
    private BelotGame game;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Seat seat;

    @Column(nullable = false, length = 20)
    private String username;

    /**
     * Turns the table had to take for this player because their time ran
     * out, over the whole game. The third gives the game away.
     */
    @Column(name = "missed_turns", nullable = false)
    private int missedTurns;

    /** Played by the computer ({@code bg.deck.belot.bot}), not by a person. */
    @Column(nullable = false)
    private boolean bot = false;

    /**
     * Waiting for a fourth, this player has said yes to computers in the
     * free seats. The table is filled once every person at it has.
     */
    @Column(name = "wants_computers", nullable = false)
    private boolean wantsComputers = false;

    public BelotSeat(Seat seat, String username) {
        this.seat = seat;
        this.username = username;
    }

    /** A seat for the computer, under the name the table shows it by. */
    public static BelotSeat computer(Seat seat, String name) {
        BelotSeat taken = new BelotSeat(seat, name);
        taken.bot = true;
        return taken;
    }

    public Team team() {
        return Team.of(seat);
    }

    /** One more turn the table took for them. @return how many that makes */
    public int missTurn() {
        return ++missedTurns;
    }
}
