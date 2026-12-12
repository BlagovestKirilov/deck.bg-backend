package bg.deck.common.controller;

import bg.deck.common.constant.Constants;
import bg.deck.common.model.response.HealthResponse;
import bg.deck.common.model.response.MaintenanceResponse;
import bg.deck.common.service.MaintenanceGate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The two questions the client asks before it shows anything, open to
 * everyone and answered from memory.
 *
 * <ul>
 *   <li>{@code /health} - is the server up? No answer and the client shows its
 *       maintenance screen.</li>
 *   <li>{@code /maintenance} - has an admin closed the site? Then the client
 *       shows the same screen to everyone but admins, and to a player in a
 *       game once that game is over.</li>
 * </ul>
 */
@RequiredArgsConstructor
@RestController
public class SiteController {

    private final MaintenanceGate maintenanceGate;

    @GetMapping("/health")
    public ResponseEntity<HealthResponse> health() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new HealthResponse(Constants.UP));
    }

    @GetMapping("/maintenance")
    public ResponseEntity<MaintenanceResponse> maintenance() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new MaintenanceResponse(maintenanceGate.isClosed()));
    }
}
