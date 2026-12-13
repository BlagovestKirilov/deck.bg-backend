package bg.deck.common.security;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import bg.deck.common.service.SiteAccessService;
import bg.deck.common.service.UserAccountService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.servlet.HandlerExceptionResolver;

import static bg.deck.common.constant.Constants.ADMIN;
import static bg.deck.common.constant.Constants.GUEST;
import static bg.deck.common.constant.Constants.USER;
import static bg.deck.common.constant.ExceptionConstants.INVALID_TOKEN;

/**
 * The filter chain, in two variants that differ in exactly one respect:
 * whether cross-origin requests are allowed.
 *
 * <p>Both are written here rather than in separate classes so the one
 * difference is visible side by side. Everything they share lives in
 * {@link #shared(HttpSecurity, HandlerExceptionResolver)} and is written once — a copy that drifts is a
 * hole in one environment that does not show up in the other.
 */
@RequiredArgsConstructor
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final UserAccountService userAccountService;
    // Asked lazily: it reaches every game's services, which need not exist
    // yet while the filter chain is being built.
    private final ObjectProvider<SiteAccessService> siteAccess;

    /**
     * Local development: CORS allowed.
     *
     * <p>Vite serves the app on its own port while Spring answers on another,
     * so every call the browser makes is cross-origin. The source is taken as a
     * method parameter rather than a field because it is only resolved when
     * this bean is created — under any other profile the bean does not exist
     * and is never asked for.
     */
    @Bean
    @Profile("dev")
    public SecurityFilterChain devSecurityFilterChain(HttpSecurity http,
                                                      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
                                                      CorsConfigurationSource corsConfigurationSource) {
        return shared(http, resolver)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .build();
    }

    /**
     * Every deployed environment: no CORS.
     *
     * <p>nginx serves the site and proxies the API under the same origin, so
     * the browser never makes a cross-origin request and there is nothing to
     * allow. The disable is not redundant: Spring Security applies
     * {@code cors(withDefaults())} by itself whenever a
     * {@code UrlBasedCorsConfigurationSource} bean is present in the context
     * (see {@code HttpSecurityConfiguration.applyCorsIfAvailable}). Without
     * this line, one such bean declared without a {@code dev} profile would
     * silently switch CORS on in production.
     *
     * <p>Bound to {@code !dev} rather than to {@code prod} on purpose. Were it
     * named after one profile, running under any third profile would match
     * neither bean, leaving the application with no filter chain at all — which
     * fails open, with every endpoint unauthenticated. This way anything that
     * is not development gets the locked-down chain.
     */
    @Bean
    @Profile("!dev")
    public SecurityFilterChain prodSecurityFilterChain(HttpSecurity http,
                                                       @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        return shared(http, resolver)
                .cors(AbstractHttpConfigurer::disable)
                .build();
    }

    /**
     * Stateless JWT auth and the endpoint rules, identical in every profile.
     *
     * <p>CSRF is off because there is nothing for it to protect: the only
     * credential is a JWT read from the {@code Authorization} header, no cookie
     * or session is ever issued, and a browser does not attach that header to a
     * request another site triggers. <b>That stops being true the moment any
     * credential moves into a cookie</b> — if a refresh token is ever stored
     * that way, CSRF protection has to come back, or {@code SameSite=Strict}
     * has to take its place.
     */
    /**
     * The resolver is the one {@code GlobalExceptionHandler} is reached through,
     * so a refusal from {@link MaintenanceFilter} has the same body as one
     * from a controller.
     */
    private HttpSecurity shared(HttpSecurity http, HandlerExceptionResolver resolver) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/auth/**").permitAll()
                        // Is the server up, has an admin closed the site - asked
                        // before anything is shown, signed in or not.
                        .requestMatchers("/health", "/maintenance").permitAll()
                        // Liveness for the deploy, and nothing else: only
                        // health is exposed, and it answers UP or DOWN without
                        // saying anything about why.
                        .requestMatchers("/actuator/health").permitAll()
                        // Metrics for Grafana. Open here because the port they
                        // are served on in prod is not: it is published to the
                        // server's own 127.0.0.1 and nginx never forwards it.
                        .requestMatchers("/actuator/prometheus").permitAll()
                        // What the deploy reads before a restart, on the same
                        // unforwarded port: read only, counts and a flag.
                        .requestMatchers("/actuator/maintenance").permitAll()
                        // A guest plays the computer and nothing else: never a
                        // search for people, nor belot's record. The rest of a
                        // game's endpoints act on the caller's own table, and a
                        // guest's tables have only the computer at them; a
                        // ranked or filled game against it is refused in the
                        // controllers (GuestNotAllowedException).
                        .requestMatchers("/santase/search", "/santase/cancel-search",
                                "/tabla/search", "/tabla/cancel-search",
                                "/belot/search", "/belot/profile").hasAnyRole(USER, ADMIN)
                        // An admin is a player too.
                        .requestMatchers("/santase/**").hasAnyRole(USER, ADMIN, GUEST)
                        .requestMatchers("/tabla/**").hasAnyRole(USER, ADMIN, GUEST)
                        .requestMatchers("/belot/**").hasAnyRole(USER, ADMIN, GUEST)
                        .requestMatchers("/friends/**").hasAnyRole(USER, ADMIN)
                        .requestMatchers("/user/confirm-deletion").permitAll()
                        .requestMatchers("/user/**").hasAnyRole(USER, ADMIN)
                        .requestMatchers("/admin/**").access(isAdmin())
                        // The socket's handshake is open; the socket is not. A
                        // browser cannot put a header on a WebSocket handshake,
                        // which is why the token used to ride in the URL and
                        // land in every access log. Authentication happens one
                        // frame later, on STOMP CONNECT, in
                        // StompAuthChannelInterceptor: without a valid token
                        // the connection is refused, and a connected player can
                        // only subscribe to their own topics. Opening the
                        // handshake buys an anonymous caller nothing but a
                        // socket that refuses to talk.
                        .requestMatchers("/ws-game/**").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(handling -> handling.authenticationEntryPoint(unauthorized()))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new MaintenanceFilter(siteAccess, resolver), AuthorizationFilter.class);
    }

    /**
     * The database decides who is an admin, not the token.
     *
     * <p>The role in a token is what it was when the token was minted, and a
     * token lives for its whole lifetime: an admin demoted by hand would keep
     * the admin page until it ran out, and somebody just made one would wait
     * for a new token. Reading the role per request costs one indexed lookup,
     * on a page a handful of people open.
     *
     * <p>No token at all is answered 401 like everywhere else; a player who is
     * not an admin, 403.
     */
    private AuthorizationManager<RequestAuthorizationContext> isAdmin() {
        return (authentication, context) -> {
            var caller = authentication.get();
            boolean admin = caller != null
                    && caller.isAuthenticated()
                    && !(caller instanceof AnonymousAuthenticationToken)
                    && userAccountService.isAdmin(caller.getName());
            return new AuthorizationDecision(admin);
        };
    }

    /**
     * The answer to a request that needed authentication and did not have it:
     * 401, the same status and body the JWT filter used to write itself.
     *
     * <p>Spring's own default here is 403, which the client does not act on —
     * it renews the session on a 401 and on nothing else. Stated explicitly,
     * an expired token still ends in a renewed session and the request going
     * through, exactly as before, while a request that needs no token is no
     * longer refused over the token it happens to carry.
     */
    private static AuthenticationEntryPoint unauthorized() {
        return (request, response, authException) -> {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.getWriter().write(INVALID_TOKEN);
        };
    }
}
