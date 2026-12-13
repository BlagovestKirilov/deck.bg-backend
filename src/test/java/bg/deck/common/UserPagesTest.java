package bg.deck.common;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The two pages under the name in the top bar, each asked for on its own:
 * the statistics (a record per game) and the settings (the account itself).
 */
@DisplayName("The statistics and settings pages")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:userpages;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class UserPagesTest {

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
        user.setIsEmailConfirmed(false);
        accounts.save(user);
    }

    @AfterEach
    void tearDown() {
        accounts.findByUsername("petko91").ifPresent(accounts::delete);
    }

    @Test
    @DisplayName("the settings carry the name, the address, whether it is confirmed and the language")
    void settings() throws Exception {
        mvc.perform(get("/user/settings").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("petko91"))
                .andExpect(jsonPath("$.email").value("petko@deck.bg"))
                .andExpect(jsonPath("$.isEmailConfirmed").value(false))
                .andExpect(jsonPath("$.language").value("bg"));
    }

    @Test
    @DisplayName("the statistics carry a record for every game, a new player's empty")
    void stats() throws Exception {
        mvc.perform(get("/user/stats").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.SANTASE.wins").value(0))
                .andExpect(jsonPath("$.stats.TABLA.losses").value(0))
                .andExpect(jsonPath("$.stats.BELOT.wins").value(0));
    }

    @Test
    @DisplayName("neither is open to anybody signed out")
    void needsSignIn() throws Exception {
        mvc.perform(get("/user/settings")).andExpect(status().isUnauthorized());
        mvc.perform(get("/user/stats")).andExpect(status().isUnauthorized());
    }

    private String bearer() {
        return "Bearer " + jwt.generateToken(accounts.findByUsername("petko91").orElseThrow());
    }
}
