package bg.deck.common.repository;

import bg.deck.common.model.Guest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/** Owned by {@link bg.deck.common.service.GuestService}. */
public interface GuestRepository extends JpaRepository<Guest, UUID> {

    boolean existsByUsername(String username);

    Optional<Guest> findByUsername(String username);
}
