package bg.deck.common.controller;

import bg.deck.common.constant.Constants;
import bg.deck.common.model.response.MaintenanceStatus;
import bg.deck.common.service.MaintenanceService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * {@code /actuator/maintenance}: what the deploy asks before it restarts the
 * backend - are new games stopped, and how many are still being played.
 *
 * <p>Read only, and on the management port, which is published to the
 * server's own 127.0.0.1 and never forwarded by nginx. Stopping games is the
 * admin page's, behind the admin role.
 */
@RequiredArgsConstructor
@Component
@Endpoint(id = Constants.MAINTENANCE_ENDPOINT)
public class MaintenanceEndpoint {

    private final MaintenanceService maintenanceService;

    @ReadOperation
    public MaintenanceStatus status() {
        return maintenanceService.status();
    }
}
