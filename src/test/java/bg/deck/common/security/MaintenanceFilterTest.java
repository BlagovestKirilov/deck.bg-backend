package bg.deck.common.security;

import bg.deck.common.exception.MaintenanceException;
import bg.deck.common.service.SiteAccessService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Every endpoint while the site is closed")
class MaintenanceFilterTest {

    private final SiteAccessService access = mock(SiteAccessService.class);
    private final HandlerExceptionResolver resolver = mock(HandlerExceptionResolver.class);
    private final FilterChain chain = mock(FilterChain.class);
    private final MaintenanceFilter filter;

    @SuppressWarnings("unchecked")
    MaintenanceFilterTest() {
        ObjectProvider<SiteAccessService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(access);
        filter = new MaintenanceFilter(provider, resolver);
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest get(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        return request;
    }

    private void signedInAs(String username) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                username, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @Test
    @DisplayName("open: everything goes through")
    void openPassesEverything() throws Exception {
        when(access.isClosed()).thenReturn(false);
        MockHttpServletRequest request = get("/friends");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("closed: a profile, friends or a password change is refused with the maintenance message")
    void closedRefusesTheRest() throws Exception {
        when(access.isClosed()).thenReturn(true);
        signedInAs("petko91");
        for (String path : List.of("/user/profile", "/friends", "/user/change-password", "/services")) {
            MockHttpServletRequest request = get(path);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, chain);

            verify(chain, never()).doFilter(request, response);
            verify(resolver).resolveException(eq(request), eq(response), isNull(), any(MaintenanceException.class));
        }
    }

    @Test
    @DisplayName("closed: health, maintenance, sign-in, token refresh and the socket stay open")
    void closedKeepsTheWayBack() throws Exception {
        when(access.isClosed()).thenReturn(true);
        for (String path : List.of("/health", "/maintenance", "/auth/refresh", "/auth/login", "/ws-game/info", "/actuator/maintenance")) {
            MockHttpServletRequest request = get(path);
            MockHttpServletResponse response = new MockHttpServletResponse();

            filter.doFilter(request, response, chain);

            verify(chain).doFilter(request, response);
        }
    }

    @Test
    @DisplayName("closed: whatever the site lets in - an admin's admin page, a game being finished - goes through")
    void closedLetsInWhomItShould() throws Exception {
        when(access.isClosed()).thenReturn(true);
        when(access.letsIn("boss", "GET", "/admin/maintenance")).thenReturn(true);
        signedInAs("boss");
        MockHttpServletRequest request = get("/admin/maintenance");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }
}
