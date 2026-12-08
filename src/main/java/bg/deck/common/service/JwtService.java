package bg.deck.common.service;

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

    public String generateToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(ROLE, user.getRole().name());
        claims.put(USERNAME, user.getUsername());
        claims.put(TOKEN_KIND, TokenKind.ACCESS.name());
        claims.put(TOKEN_VERSION, user.getTokenVersion());
        return buildToken(claims, user, jwtProperties.expiration());
    }

    public String generateRefreshToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(ROLE, user.getRole().name());
        claims.put(USERNAME, user.getUsername());
        claims.put(TOKEN_KIND, TokenKind.REFRESH.name());
        claims.put(TOKEN_VERSION, user.getTokenVersion());
        return buildToken(claims, user, jwtProperties.refreshExpiration());
    }

    private String buildToken(Map<String, Object> claims, User user, long expiration) {
        return Jwts.builder()
                .claims(claims)
                .subject(user.getUsername())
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
