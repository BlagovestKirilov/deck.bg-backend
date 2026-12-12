package bg.deck.common.model.response;

/**
 * The server is up and answering.
 *
 * @param status always {@code UP}: a server that is not up gives no answer
 */
public record HealthResponse(String status) {
}
