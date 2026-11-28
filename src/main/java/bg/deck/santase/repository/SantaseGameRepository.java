package bg.deck.santase.repository;

import bg.deck.santase.model.SantaseGame;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;
import java.time.Instant;

/** Santase games. Owned by SantaseTableService, and spoken to by nothing else. */
public interface SantaseGameRepository extends JpaRepository<SantaseGame, UUID> {

    /** The games this player is still in, newest first. There is never more than one. */
    @Query("""
                 SELECT game FROM SantaseGame game
                 WHERE (game.firstPlayer.username = :username
                    OR game.secondPlayer.username = :username)
                 AND game.winner IS NULL
                 ORDER BY game.createdAt DESC
            """)
    List<SantaseGame> findActiveGamesByUsername(@Param("username") String username);

    /**
     * The id of the game this player is still in, newest first — the id alone,
     * for the question asked each time a game screen opens, so the seats and
     * the state are not loaded just to be thrown away.
     */
    @Query("""
                 SELECT game.id FROM SantaseGame game
                 WHERE (game.firstPlayer.username = :username
                    OR game.secondPlayer.username = :username)
                 AND game.winner IS NULL
                 ORDER BY game.createdAt DESC
            """)
    List<UUID> findActiveGameIdsByUsername(@Param("username") String username);

    /** The games this player has finished, newest first. */
    @Query("""
                 SELECT game FROM SantaseGame game
                 WHERE (game.firstPlayer.username = :username
                    OR game.secondPlayer.username = :username)
                 AND game.winner IS NOT NULL
                 ORDER BY game.createdAt DESC
            """)
    List<SantaseGame> findFinishedGamesByUsername(@Param("username") String username, Pageable page);

    /** Every game still being played: what the turn timer re-arms after a restart. */
    @Query("SELECT game FROM SantaseGame game WHERE game.winner IS NULL")
    List<SantaseGame> findAllActive();

    /**
     * Games being played now: no winner yet, and a move since then. The move
     * is the state's, which changes each turn; the game row itself does not.
     */
    long countByWinnerIsNullAndStateUpdatedAtGreaterThanEqual(Instant movedSince);

    /** Games started since then, friendly or ranked. */
    long countByCreatedAtGreaterThanEqualAndFriendly(Instant since, boolean friendly);

    /** Games finished since then. */
    long countByFinishedAtGreaterThanEqual(Instant since);
}
