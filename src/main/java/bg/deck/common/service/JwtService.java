package bg.deck.common.service;

import bg.deck.common.enums.Role;
import bg.deck.common.enums.TokenKind;
import bg.deck.common.model.User;
import bg.deck.common.security.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static bg.deck.common.constant.Constants.ROLE;
import static bg.deck.common.constant.Constants.TOKEN_KIND;
import static bg.deck.common.constant.Constants.TOKEN_VERSION;
import static bg.deck.common.constant.Constants.USERNAME;

@RequiredArgsConstructor
@Service
public class JwtService {

    private final JwtProperties jwtProperties;
    private final UserAccountService userAccountService;
    private final GuestService guestService;

    public String generateToken(User user) {
        return token(user.getRole(), user.getUsername(), TokenKind.ACCESS, user.getTokenVersion(),
                jwtProperties.expiration());
    }

    public String generateRefreshToken(User user) {
        return token(user.getRole(), user.getUsername(), TokenKind.REFRESH, user.getTokenVersion(),
                jwtProperties.refreshExpiration());
    }

    /** A guest's access token: {@link Role#ROLE_GUEST}, session number 0. */
    public String generateGuestToken(String guest) {
        return token(Role.ROLE_GUEST, guest, TokenKind.ACCESS, 0, jwtProperties.expiration());
    }

    public String generateGuestRefreshToken(String guest) {
        return token(Role.ROLE_GUEST, guest, TokenKind.REFRESH, 0, jwtProperties.refreshExpiration());
    }

    private String token(Role role, String username, TokenKind kind, int version, long expiration) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(ROLE, role.name());
        claims.put(USERNAME, username);
        claims.put(TOKEN_KIND, kind.name());
        claims.put(TOKEN_VERSION, version);
        return buildToken(claims, username, expiration);
    }

    private String buildToken(Map<String, Object> claims, String subject, long expiration) {
        return Jwts.builder()
                .claims(claims)
                .subject(subject)
                .issuedAt(new Date(System.currentTimeMillis()))
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSignInKey())
                .compact();
    }

    private SecretKey getSignInKey() {
        byte[] keyBytes = Decoders.BASE64.decode(jwtProperties.secretKey());
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    /** Whether this token is a guest's. */
    public boolean isGuest(String token) {
        return Role.ROLE_GUEST.name().equals(extractRole(token));
    }

    public String extractRole(String token) {
        return extractAllClaims(token).get(ROLE, String.class);
    }

    /**
     * Whether this token is accepted as this kind, now.
     *
     * <p>Three things beyond its signature and its date, which reading it
     * already checks. It is the kind asked for: an access token is not
     * exchanged for a new pair, and a refresh token opens nothing. Its
     * account still exists. And it belongs to the account's sessions as they
     * stand: a token minted before the password last changed is refused.
     *
     * <p>A token minted before tokens carried a kind or a number says
     * neither. It is taken as either kind and as number 0, so nobody was
     * signed out by the release that added them; the last of those runs out
     * one refresh lifetime after it, and the two defaults can go then.
     */
    public boolean accepts(String token, TokenKind kind) {
        Claims claims = extractAllClaims(token);
        if (claims.getExpiration().before(new Date())) {
            return false;
        }
        String minted = claims.get(TOKEN_KIND, String.class);
        if (minted != null && !kind.name().equals(minted)) {
            return false;
        }
        // A guest has no account and no sessions to end: the token is good
        // while the guest is known. The role is signed, so it cannot be claimed.
        if (Role.ROLE_GUEST.name().equals(claims.get(ROLE, String.class))) {
            return guestService.exists(claims.getSubject());
        }
        Integer version = claims.get(TOKEN_VERSION, Integer.class);
        int sessions = version == null ? 0 : version;
        return userAccountService.tokenVersion(claims.getSubject())
                .filter(current -> current == sessions)
                .isPresent();
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        final Claims claims = extractAllClaims(token);
        return claimsResolver.apply(claims);
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSignInKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
