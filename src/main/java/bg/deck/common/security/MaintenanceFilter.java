package bg.deck.common.security;

import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.MaintenanceException;
import bg.deck.common.service.SiteAccessService;
import bg.deck.common.util.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.List;

/**
 * While the site is closed for an update, every request is refused with 503
 * and the maintenance message - except from those {@link SiteAccessService}
 * lets in, and except the few paths that must keep working for anyone.
 *
 * <p>The client shows its maintenance screen first and sends nothing while it
 * is up; this is what makes that true for a page that was left open, an old
 * client, or anyone calling the API by hand.
 *
 * <p>Runs after authorization, so a request with no valid session is still
 * answered 401 first and the client renews it. Not a bean: Spring Boot would
 * register a filter bean a second time, outside the security chain.
 */
@RequiredArgsConstructor
public class MaintenanceFilter extends OncePerRequestFilter {

    /**
     * Always answered, and nothing else. {@code /health} and
     * {@code /maintenance} are how the client finds out; a sign-in, because
     * an admin must be able to sign in (the controller turns everyone else
     * away with the same message); a token refresh, so players in a game stay
     * signed in; the e-mail confirmation link, which while closed only leads
     * to the site (the controller's doing) and leaves the link good for later;
     * actuator is the deploy's own view, on a port nginx never forwards; the
     * socket handshake carries no request of its own. Every other path - the
     * rest of {@code /auth} included - is {@link SiteAccessService}'s to allow.
     */
    private static final List<String> ALWAYS_OPEN = List.of(
            "/health", "/maintenance", "/auth/login", "/auth/refresh", "/auth/confirm-email",
            "/actuator/", "/ws-game", "/error");

    private final ObjectProvider<SiteAccessService> siteAccess;
    private final HandlerExceptionResolver resolver;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        SiteAccessService access = siteAccess.getObject();
        if (!access.isClosed() || alwaysOpen(request) || access.letsIn(AuthenticatedUser.usernameOrNull(), request.getMethod(), path(request))) {
            chain.doFilter(request, response);
            return;
        }
        resolver.resolveException(request, response, null, new MaintenanceException(ExceptionConstants.SITE_CLOSED));
    }

    /** The path within the application, as {@code /friends/requests}. */
    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private static boolean alwaysOpen(HttpServletRequest request) {
        String path = path(request);
        return ALWAYS_OPEN.stream().anyMatch(open -> open.endsWith("/")
                ? path.startsWith(open)
                : path.equals(open) || path.startsWith(open + "/"));
    }
}
