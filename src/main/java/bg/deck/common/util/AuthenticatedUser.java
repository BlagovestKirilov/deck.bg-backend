package bg.deck.common.util;

import bg.deck.common.enums.Role;
import bg.deck.common.exception.GuestNotAllowedException;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Objects;

/**
 * The name on the current request's token.
 *
 * <p>Reads the security context and nothing else — no table, no repository — so
 * a part of the service that must not touch another's data can still know who
 * is calling.
 */
@UtilityClass
public class AuthenticatedUser {

    public static String username() {
        return Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getName();
    }

    /** True when the caller is a guest, who plays the computer only. */
    public static boolean isGuest() {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        return caller != null && caller.getAuthorities().stream()
                .anyMatch(authority -> Role.ROLE_GUEST.name().equals(authority.getAuthority()));
    }

    /** Refuses a guest: what follows needs an account. */
    public static void requireNotGuest() {
        if (isGuest()) {
            throw new GuestNotAllowedException();
        }
    }

    /** The signed-in caller's name, or null on a request with no valid session. */
    public static @Nullable String usernameOrNull() {
        Authentication caller = SecurityContextHolder.getContext().getAuthentication();
        if (caller == null || !caller.isAuthenticated() || caller instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return caller.getName();
    }
}
