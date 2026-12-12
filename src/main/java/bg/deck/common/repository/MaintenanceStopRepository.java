package bg.deck.common.repository;

import bg.deck.common.model.MaintenanceStop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Owned by {@link bg.deck.common.service.MaintenanceGate}. */
public interface MaintenanceStopRepository extends JpaRepository<MaintenanceStop, UUID> {

    /** The closing in force, the earliest if there were ever two. */
    Optional<MaintenanceStop> findFirstByActiveTrueOrderByCreatedAtAsc();

    List<MaintenanceStop> findByActiveTrue();
}
