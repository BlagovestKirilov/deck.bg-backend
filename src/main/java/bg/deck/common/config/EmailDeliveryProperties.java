package bg.deck.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Whether emails really go out.
 *
 * @param send true only in the prod profile (application.yml). Anywhere else -
 *             a developer's machine, the tests - an email is written to the
 *             log instead of sent, so nobody real is ever written to from a
 *             machine that is not the live site.
 */
@ConfigurationProperties(prefix = "deck.email")
public record EmailDeliveryProperties(boolean send) {
}
