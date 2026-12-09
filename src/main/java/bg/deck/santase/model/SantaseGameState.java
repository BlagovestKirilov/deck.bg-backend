package bg.deck.santase.model;

import bg.deck.common.model.TurnClock;
import bg.deck.common.model.base.BaseEntity;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.List;

/** The deal being played: the deck, the trump, whose turn it is and until when. */
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(schema = "santase", name = "game_state")
public class SantaseGameState extends BaseEntity implements TurnClock {

    /**
     * Santase's budget for one turn: 20s to act, then a 10s "still there?"
     * warning, plus 3s of slack so the client always reaches the warning before
     * this deadline does.
     */
    public static final int TURN_SECONDS = 33;

    /**
     * How long the player cutting has before the deck is cut for them. The
     * cut changes nothing - the cards were dealt before it - so running out
     * of time for it costs nothing either. Belot's cut has the same.
     */
    public static final int CUT_SECONDS = 8;

    /**
     * How long the deal takes to be played out on the screens after the cut:
     * the leader's clock starts once their cards are in their hand.
     */
    public static final int DEAL_SECONDS = 5;

    /** The cards in a сантасе deck: where it can be cut is between the second and the second from last. */
    public static final int DECK_SIZE = 24;

    /**
     * The deck in the order it is drawn from: the first card is the next one
     * drawn, the last is the trump. The order is stored — the rows' own order
     * is not one.
     */
    @ElementCollection
    @CollectionTable(schema = "santase", name = "deck", joinColumns = @JoinColumn(name = "state_id"))
    @OrderColumn(name = "card_index")
    private List<Card> deck;

    @Embedded
    @AttributeOverride(name = "id", column = @Column(name = "trump_card_id"))
    @AttributeOverride(name = "suit", column = @Column(name = "trump_card_suit"))
    @AttributeOverride(name = "rank", column = @Column(name = "trump_card_rank"))
    private Card trumpCard;

    @ManyToOne
    private SantaseSeat firstTurnPlayer;

    @ManyToOne
    private SantaseSeat inTurnPlayer;

    @ManyToOne
    private SantaseSeat closedByPlayer;

    private Instant nextMoveTime;

    /**
     * Where this deal's deck was cut, counted from the top; null while it is
     * waiting to be cut, when nothing may be played. Purely the picture of a
     * cut: the cards were dealt before it. 0 for a deal from before the cut
     * existed.
     */
    @Builder.Default
    private Integer cutAt = 0;

    /** Which deal of the game this is, from 1: what a screen tells a new deal by. */
    @Builder.Default
    @Column(nullable = false)
    private int dealNumber = 0;

    public boolean isClosed() {
        return this.closedByPlayer != null;
    }

    /** The deck is dealt and waits for the player who leads to cut it. */
    public boolean isAwaitingCut() {
        return this.cutAt == null;
    }

    /** When the cutter's time began, while the deck waits to be cut; null otherwise. */
    public Instant cutStartedAt() {
        return isAwaitingCut() && nextMoveTime != null ? nextMoveTime.minusSeconds(CUT_SECONDS) : null;
    }

    /** When the deck is cut for a cutter who has not, while it waits; null otherwise. */
    public Instant cutDeadline() {
        return isAwaitingCut() ? nextMoveTime : null;
    }

    /** A new deal, waiting to be cut: the cutter has {@link #CUT_SECONDS} for it. */
    public void awaitCut() {
        this.dealNumber += 1;
        this.cutAt = null;
        this.nextMoveTime = Instant.now().plusSeconds(CUT_SECONDS);
    }

    /**
     * The game has just started, everyone being at the table: the cutter's
     * time for the first cut is counted from now, not from when the game was
     * made.
     */
    public void restartCutClock() {
        if (isAwaitingCut()) {
            this.nextMoveTime = Instant.now().plusSeconds(CUT_SECONDS);
        }
    }

    /**
     * The deck is cut here. The leader's turn starts once the deal has been
     * played out on the screens.
     */
    public void cut(int at) {
        this.cutAt = at;
        this.nextMoveTime = Instant.now().plusSeconds(DEAL_SECONDS + (long) TURN_SECONDS);
    }

    /** Hands the turn to {@code inTurnPlayer} and restarts the clock. */
    public void setInTurnPlayer(SantaseSeat inTurnPlayer) {
        this.inTurnPlayer = inTurnPlayer;
        this.extendNextMoveTime();
    }

    @Override
    public int turnSeconds() {
        return TURN_SECONDS;
    }

    @Override
    public void extendNextMoveTime() {
        this.nextMoveTime = Instant.now().plusSeconds(turnSeconds());
    }

    public boolean isInTurn(SantaseSeat player) {
        return player.equals(this.inTurnPlayer);
    }
}
