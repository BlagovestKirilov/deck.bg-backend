package bg.deck.common.model.response;

/**
 * Whether an admin has closed the site for an update.
 *
 * @param maintenance true while it is closed: only admins sign in, and nobody
 *                    else starts a new game
 */
public record MaintenanceResponse(boolean maintenance) {
}
