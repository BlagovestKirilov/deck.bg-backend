package bg.deck.common.service;

import bg.deck.common.model.dto.TableLineup;

import java.util.UUID;

/**
 * Seats four friends at a private table of a game for four, once all of them
 * have said yes — the four-player counterpart of {@link ChallengeStarter}.
 *
 * <p>Implemented by each game for four in its own package, so
 * {@link TableInviteService} can start one without {@code common} knowing
 * which games there are.
 */
public interface TableStarter {

    /** The game's code as the catalogue spells it. */
    String code();

    /**
     * Seats the four at a new table that counts for none of them — no rating,
     * no record — deals, and tells every screen.
     *
     * @return the new game's id
     */
    UUID startFriendly(TableLineup lineup);
}
