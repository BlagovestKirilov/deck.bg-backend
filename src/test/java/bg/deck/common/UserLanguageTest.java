package bg.deck.common;

import bg.deck.common.enums.Language;
import bg.deck.common.enums.Role;
import bg.deck.common.model.User;
import bg.deck.common.service.JwtService;
import bg.deck.common.service.UserAccountService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The language an account reads the site in, through the real security chain:
 * Bulgarian until it is changed, kept once it is, and nothing but the two it knows.
 */
@DisplayName("An account's language")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:userlanguage;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class UserLanguageTest {

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;
    @Autowired private UserAccountService accounts;
    @Autowired private JwtService jwt;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        accounts.findByUsername("petko91").ifPresent(accounts::delete);
        User user = new User();
        user.setUsername("petko91");
        user.setEmail("petko@deck.bg");
        user.setPassword("not-a-real-hash");
        user.setRole(Role.ROLE_USER);
        user.setIsEmailConfirmed(true);
        accounts.save(user);
    }

    @AfterEach
    void tearDown() {
        // The accounts registered below stay: their confirmation links hold on
        // to them, and the database is this class's own, gone when it ends.
        accounts.findByUsername("petko91").ifPresent(accounts::delete);
    }

    @Test
    @DisplayName("a registration keeps the language it was made in; one from an older client reads Bulgarian")
    void registrationKeepsItsLanguage() throws Exception {
        register("anglo1", "anglo@deck.bg", ",\"language\":\"en\"").andExpect(status().isOk());
        register("plain1", "plain@deck.bg", "").andExpect(status().isOk());
        register("odd1", "odd@deck.bg", ",\"language\":\"de\"").andExpect(status().isBadRequest());

        assertThat(accounts.findByUsername("anglo1").orElseThrow().getLanguage()).isEqualTo(Language.EN);
        assertThat(accounts.findByUsername("plain1").orElseThrow().getLanguage()).isEqualTo(Language.BG);
        assertThat(accounts.findByUsername("odd1")).isEmpty();
    }

    private org.springframework.test.web.servlet.ResultActions register(String username, String email, String extra)
            throws Exception {
        String body = "{\"username\":\"" + username + "\",\"password\":\"secret12\",\"email\":\"" + email + "\"" + extra + "}";
        return mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("a new account reads Bulgarian, and the profile says so")
    void bulgarianByDefault() throws Exception {
        mvc.perform(get("/user/profile").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("bg"));
    }

    @Test
    @DisplayName("English, once picked, is kept and comes back on the profile")
    void englishIsKept() throws Exception {
        mvc.perform(put("/user/language").header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"en\"}"))
                .andExpect(status().isNoContent());

        assertThat(accounts.findByUsername("petko91").orElseThrow().getLanguage()).isEqualTo(Language.EN);
        mvc.perform(get("/user/profile").header("Authorization", bearer()))
                .andExpect(jsonPath("$.language").value("en"));
    }

    @Test
    @DisplayName("a language it does not know, or none, is refused and changes nothing")
    void unknownIsRefused() throws Exception {
        for (String body : new String[]{"{\"language\":\"fr\"}", "{}", "{\"language\":null}"}) {
            mvc.perform(put("/user/language").header("Authorization", bearer())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        assertThat(accounts.findByUsername("petko91").orElseThrow().getLanguage()).isEqualTo(Language.BG);
    }

    @Test
    @DisplayName("nobody signed in cannot set one")
    void needsSignIn() throws Exception {
        mvc.perform(put("/user/language").contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"en\"}"))
                .andExpect(status().isUnauthorized());
    }

    private String bearer() {
        return "Bearer " + jwt.generateToken(accounts.findByUsername("petko91").orElseThrow());
    }
}
