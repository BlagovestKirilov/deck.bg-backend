package bg.deck.belot.repository;

import bg.deck.belot.model.BelotGame;
import bg.deck.belot.enums.BelotGameStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.repository.query.Param;

public interface BelotGameRepository extends JpaRepository<BelotGame, UUID> {

    /** Tables still short of players, oldest first, so nobody waits twice. */
    List<BelotGame> findByStatusOrderByCreatedAtAsc(BelotGameStatus status);

    /** Every table this player has ever sat at, finished ones included. */
    @Query("""
            select game from BelotGame game
              join game.seats seat
             where seat.username = :username
            """)
    List<BelotGame> findGamesOf(String username);

    /** The finished tables this player sat at, newest first. */
    @Query("""
            select game from BelotGame game
              join game.seats seat
             where seat.username = :username
               and game.status = bg.deck.belot.enums.BelotGameStatus.FINISHED
             order by game.updatedAt desc
            """)
    List<BelotGame> findFinishedGamesOf(String username, Pageable page);

    /** The table this player is at, if they are at one. */
    @Query("""
            select game from BelotGame game
              join game.seats seat
             where seat.username = :username
               and game.status <> bg.deck.belot.enums.BelotGameStatus.FINISHED
            """)
    Optional<BelotGame> findUnfinishedGameOf(String username);

    /** Players sitting at tables in this state — at WAITING ones, those waiting for the table to fill. */
    @Query("select count(seat) from BelotGame game join game.seats seat where game.status = :status")
    long countSeatsByStatus(@Param("status") BelotGameStatus status);

    /** Tables in this state. */
    long countByStatus(BelotGameStatus status);

    /** Tables opened since then that are no longer waiting — a game was dealt —, friendly or ranked. */
    long countByCreatedAtGreaterThanEqualAndStatusNotAndFriendly(Instant since, BelotGameStatus status,
                                                                 boolean friendly);

    /** Tables in this state, last changed since then — FINISHED ones, finished since then. */
    long countByStatusAndUpdatedAtGreaterThanEqual(BelotGameStatus status, Instant since);
}
