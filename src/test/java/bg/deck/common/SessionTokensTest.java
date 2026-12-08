package bg.deck.common;

import bg.deck.common.enums.Role;
import bg.deck.common.model.User;
import bg.deck.common.service.JwtService;
import bg.deck.common.service.UserAccountService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Which tokens are accepted where, through the real security chain: each kind
 * only for what it is for, and none from before the password changed or from
 * an account that is gone.
 */
@DisplayName("Session tokens")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:sessiontokens;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class SessionTokensTest {

    private static final String OLD_PASSWORD = "first-pass1";
    private static final String NEW_PASSWORD = "second-pass2";

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;
    @Autowired private UserAccountService accounts;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwt;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        // Kept from test to test - a link mailed to it holds it in place -
        // and only its password put back.
        User user = accounts.findByUsername("petko91").orElseGet(() -> account("petko91", "petko@deck.bg"));
        user.setPassword(passwordEncoder.encode(OLD_PASSWORD));
        accounts.save(user);
    }

    private User account(String username, String email) {
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(OLD_PASSWORD));
        user.setRole(Role.ROLE_USER);
        user.setIsEmailConfirmed(true);
        return accounts.save(user);
    }

    @Test
    @DisplayName("a refresh token opens nothing")
    void refreshTokenIsNotAnAccessToken() throws Exception {
        mvc.perform(get("/user/profile").header("Authorization", "Bearer " + refresh()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/user/profile").header("Authorization", "Bearer " + access()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("an access token is not exchanged for a new pair")
    void accessTokenIsNotARefreshToken() throws Exception {
        mvc.perform(refreshWith(access())).andExpect(status().isUnauthorized());
        mvc.perform(refreshWith(refresh())).andExpect(status().isOk());
    }

    @Test
    @DisplayName("changing the password ends every session from before, and hands this one a new pair")
    void passwordChangeEndsOldSessions() throws Exception {
        String oldAccess = access();
        String oldRefresh = refresh();

        String answer = mvc.perform(post("/user/change-password")
                        .header("Authorization", "Bearer " + oldAccess)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + OLD_PASSWORD + "\",\"newPassword\":\"" + NEW_PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/user/profile").header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isUnauthorized());
        mvc.perform(refreshWith(oldRefresh)).andExpect(status().isUnauthorized());

        String newAccess = JsonPath.read(answer, "$.token");
        String newRefresh = JsonPath.read(answer, "$.refreshToken");
        mvc.perform(get("/user/profile").header("Authorization", "Bearer " + newAccess))
                .andExpect(status().isOk());
        mvc.perform(refreshWith(newRefresh)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("ten wrong passwords, and the account takes no sign-in - the right one included - and says so with a 429")
    void lockedAfterWrongPasswords() throws Exception {
        for (int i = 0; i < 10; i++) {
            mvc.perform(loginWith("wrong-pass" + i)).andExpect(status().isBadRequest());
        }
        mvc.perform(loginWith(OLD_PASSWORD)).andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("registering with an address that has an account answers as a new one does")
    void registerDoesNotSayAnAddressIsTaken() throws Exception {
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"newcomer\",\"password\":\"some-pass1\",\"email\":\"petko@deck.bg\"}"))
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(accounts.findByUsername("newcomer")).isEmpty();
    }

    @Test
    @DisplayName("a token of an account that is gone is refused")
    void deletedAccount() throws Exception {
        User ghost = account("ghost", "ghost@deck.bg");
        String token = jwt.generateToken(ghost);
        accounts.delete(ghost);

        mvc.perform(get("/user/profile").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    private String access() {
        return jwt.generateToken(accounts.findByUsername("petko91").orElseThrow());
    }

    private String refresh() {
        return jwt.generateRefreshToken(accounts.findByUsername("petko91").orElseThrow());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder loginWith(String password) {
        return post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"petko91\",\"password\":\"" + password + "\"}");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder refreshWith(String token) {
        return post("/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + token + "\"}");
    }
}
