package bg.deck.common.security;

import bg.deck.common.enums.TokenKind;
import bg.deck.common.service.JwtService;
import io.jsonwebtoken.ExpiredJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

import static bg.deck.common.constant.Constants.BEARER;

@Log4j2
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);

        if (authHeader == null || !authHeader.startsWith(BEARER)) {
            filterChain.doFilter(request, response);
            return;
        }

        // A token this filter cannot read leaves the request unauthenticated and
        // goes no further than that. Refusing it here refused the request
        // itself, including the ones that need no token at all: a browser with
        // an expired session still sends it, so opening a password-reset link
        // answered "Invalid token." about the session and never looked at the
        // link. What the request is allowed to do is for the rules below to
        // say, and an endpoint that does need authentication still answers 401
        // — from the entry point in SecurityConfig.
        try {
            String jwt = authHeader.substring(7);
            String username = jwtService.extractUsername(jwt);

            if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                String role = jwtService.extractRole(jwt);

                if (jwtService.accepts(jwt, TokenKind.ACCESS)) {
                    SimpleGrantedAuthority authority = new SimpleGrantedAuthority(role);
                    UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                            username, null, List.of(authority)
                    );
                    authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authToken);
                }
            }
        } catch (ExpiredJwtException exception) {
            // Every session's token runs out, and the client renews it on the
            // 401: nothing to warn about, unlike a token that cannot be read.
            SecurityContextHolder.clearContext();
            log.debug(exception.getMessage());
        } catch (Exception exception) {
            SecurityContextHolder.clearContext();
            log.warn(exception.getMessage());
        }

        filterChain.doFilter(request, response);
    }
}
