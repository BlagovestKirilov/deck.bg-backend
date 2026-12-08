package bg.deck.common.enums;

/**
 * What a token is for. An access token opens the API and the game socket for
 * a short while; a refresh token does one thing, which is to be exchanged for
 * a new pair. Neither is accepted where the other belongs: a stolen access
 * token that could be exchanged would never run out.
 */
public enum TokenKind {
    ACCESS,
    REFRESH
}
