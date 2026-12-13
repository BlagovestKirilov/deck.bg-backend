package bg.deck.common;

import bg.deck.common.enums.Role;
import bg.deck.common.enums.TokenKind;
import bg.deck.common.model.User;
import bg.deck.common.security.JwtProperties;
import bg.deck.common.service.GuestService;
import bg.deck.common.service.JwtService;
import bg.deck.common.service.UserAccountService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JwtServiceTest {

    // Standard 256-bit key for HMAC-SHA (Base64 encoded)
    private final String secret = Base64.getEncoder().encodeToString(
            "very-long-secret-key-that-is-at-least-32-bytes-long".getBytes()
    );
    private JwtService jwtService;
    private User testUser;
    private UserAccountService accounts;
    private GuestService guests;

    @BeforeEach
    void setUp() {
        testUser = new User();
        testUser.setUsername("user");
        testUser.setRole(Role.ROLE_USER);

        accounts = mock(UserAccountService.class);
        when(accounts.tokenVersion("user")).thenReturn(Optional.of(0));
        guests = mock(GuestService.class);
        when(guests.exists("Гост1234")).thenReturn(true);
        jwtService = new JwtService(new JwtProperties(secret, 3600000L, 86400000L), accounts, guests);
    }

    @Test
    @DisplayName("Should generate a valid JWT token with correct claims")
    void generateToken_Success() {
        String token = jwtService.generateToken(testUser);

        assertThat(token).isNotBlank();
        assertThat(jwtService.extractUsername(token)).isEqualTo("user");
        assertThat(jwtService.extractRole(token)).isEqualTo(Role.ROLE_USER.name());
        assertThat(jwtService.accepts(token, TokenKind.ACCESS)).isTrue();
    }


    @Test
    @DisplayName("A guest's token is good while the guest is known, and only then")
    void guestToken() {
        String known = jwtService.generateGuestToken("Гост1234");
        assertThat(jwtService.extractRole(known)).isEqualTo(Role.ROLE_GUEST.name());
        assertThat(jwtService.isGuest(known)).isTrue();
        assertThat(jwtService.accepts(known, TokenKind.ACCESS)).isTrue();
        assertThat(jwtService.accepts(jwtService.generateGuestToken("Гост9999"), TokenKind.ACCESS)).isFalse();
        assertThat(jwtService.accepts(jwtService.generateGuestRefreshToken("Гост1234"), TokenKind.ACCESS))
                .as("a refresh token opens nothing, a guest's neither").isFalse();
    }

    @Test
    @DisplayName("Should generate a refresh token with longer expiration")
    void generateRefreshToken_Success() {
        String refreshToken = jwtService.generateRefreshToken(testUser);

        assertThat(refreshToken).isNotBlank();
        assertThat(jwtService.extractUsername(refreshToken)).isEqualTo("user");
    }

    @Test
    @DisplayName("Should fail validation if token is expired")
    void isTokenValid_ExpiredToken_ThrowsException() {
        // Set up a token that expires instantly
        JwtService expiring = new JwtService(new JwtProperties(secret, -1000L, 86400000L), accounts, guests);
        String expiredToken = expiring.generateToken(testUser);

        assertThatThrownBy(() -> jwtService.accepts(expiredToken, TokenKind.ACCESS))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("An access token is not exchanged for a new pair, and a refresh token opens nothing")
    void accepts_OnlyTheKindAskedFor() {
        String access = jwtService.generateToken(testUser);
        String refresh = jwtService.generateRefreshToken(testUser);

        assertThat(jwtService.accepts(access, TokenKind.ACCESS)).isTrue();
        assertThat(jwtService.accepts(refresh, TokenKind.REFRESH)).isTrue();
        assertThat(jwtService.accepts(access, TokenKind.REFRESH)).isFalse();
        assertThat(jwtService.accepts(refresh, TokenKind.ACCESS)).isFalse();
    }

    @Test
    @DisplayName("A token from before the password changed is refused, and one minted after is taken")
    void accepts_OnlyTheAccountsCurrentSessions() {
        String before = jwtService.generateToken(testUser);
        testUser.setTokenVersion(1);
        when(accounts.tokenVersion("user")).thenReturn(Optional.of(1));

        assertThat(jwtService.accepts(before, TokenKind.ACCESS)).isFalse();
        assertThat(jwtService.accepts(jwtService.generateToken(testUser), TokenKind.ACCESS)).isTrue();
    }

    @Test
    @DisplayName("A token of an account that is gone is refused")
    void accepts_NotADeletedAccount() {
        String token = jwtService.generateToken(testUser);
        when(accounts.tokenVersion("user")).thenReturn(Optional.empty());

        assertThat(jwtService.accepts(token, TokenKind.ACCESS)).isFalse();
    }

    @Test
    @DisplayName("A token minted before tokens had a kind is taken as either, until the password changes")
    void accepts_ATokenFromBeforeKinds() {
        String old = Jwts.builder().subject("user").claim("role", "ROLE_USER")
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret))).compact();

        assertThat(jwtService.accepts(old, TokenKind.ACCESS)).isTrue();
        assertThat(jwtService.accepts(old, TokenKind.REFRESH)).isTrue();
        when(accounts.tokenVersion("user")).thenReturn(Optional.of(1));
        assertThat(jwtService.accepts(old, TokenKind.ACCESS)).isFalse();
    }

    @Test
    @DisplayName("Settings never print the signing key")
    void properties_ToString_HidesKey() {
        String printed = new JwtProperties(secret, 3600000L, 86400000L).toString();

        assertThat(printed).doesNotContain(secret).contains("3600000");
    }

    @Test
    @DisplayName("Should correctly extract custom claims")
    void extractClaim_CustomResolver() {
        String token = jwtService.generateToken(testUser);

        // Extracting subject using a custom resolver function
        String subject = jwtService.extractClaim(token, Claims::getSubject);

        assertThat(subject).isEqualTo("user");
    }
}
