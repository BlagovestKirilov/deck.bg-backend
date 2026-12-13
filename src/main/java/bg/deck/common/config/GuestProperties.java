package bg.deck.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Guests: visitors playing the computer without an account.
 *
 * @param maxGames how many guest games may be going at once. A guest costs
 *                 nothing to make, so without a ceiling a flood of them could
 *                 keep the computer players busy for everyone; past it a new
 *                 guest game waits until one ends, and an account is never held
 *                 back by it.
 */
@ConfigurationProperties(prefix = "deck.guest")
public record GuestProperties(int maxGames) {

    public static final int DEFAULT_MAX_GAMES = 100;

    public GuestProperties {
        if (maxGames <= 0) {
            maxGames = DEFAULT_MAX_GAMES;
        }
    }
}
