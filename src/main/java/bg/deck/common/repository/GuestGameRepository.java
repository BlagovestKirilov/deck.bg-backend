package bg.deck.common.repository;

import bg.deck.common.model.GuestGame;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Owned by {@link bg.deck.common.service.GuestPlayService}. */
public interface GuestGameRepository extends JpaRepository<GuestGame, UUID> {

    /** This guest's games not yet over - one at most, in practice. */
    List<GuestGame> findByUsernameAndFinishedAtIsNull(String username);

    List<GuestGame> findByUsername(String username);

    /** Guest games going now: started since {@code since} and not over. */
    long countByFinishedAtIsNullAndCreatedAtAfter(Instant since);
}
