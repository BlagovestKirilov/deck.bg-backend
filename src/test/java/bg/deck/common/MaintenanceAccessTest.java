package bg.deck.common;

import bg.deck.common.enums.Role;
import bg.deck.common.model.User;
import bg.deck.common.service.JwtService;
import bg.deck.common.service.MaintenanceService;
import bg.deck.common.service.UserAccountService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Every endpoint the server has, through the real security chain, while the
 * site is closed. Walks the server's own list of endpoints, so one added later
 * is covered without anyone remembering to add it here.
 */
@DisplayName("Every endpoint while the site is closed, through the real chain")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:maintenanceaccess;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class MaintenanceAccessTest {

    private static final int CLOSED = 503;

    /** Answered to anyone while closed (the controllers still turn away whom they should). */
    private static final Set<String> OPEN_TO_ALL = Set.of(
            "/health", "/maintenance", "/auth/login", "/auth/refresh", "/auth/confirm-email", "/error");

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;
    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping mappings;
    @Autowired private UserAccountService accounts;
    @Autowired private MaintenanceService maintenance;
    @Autowired private JwtService jwt;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        account("boss", "boss@deck.bg", Role.ROLE_ADMIN);
        account("petko91", "petko@deck.bg", Role.ROLE_USER);
        maintenance.setStopped("boss", true);
    }

    @AfterEach
    void openAgain() {
        maintenance.setStopped("boss", false);
        accounts.findByUsername("boss").ifPresent(accounts::delete);
        accounts.findByUsername("petko91").ifPresent(accounts::delete);
    }

    @Test
    @DisplayName("a player with no game going gets the maintenance answer from every endpoint but the few that must stay")
    void aPlayerGetsNothing() throws Exception {
        List<String> answered = new ArrayList<>();
        for (Endpoint endpoint : endpoints()) {
            if (OPEN_TO_ALL.contains(endpoint.pattern())) continue;
            if (endpoint.method() == HttpMethod.GET && endpoint.pattern().equals("/user/profile")) continue;
            int status = status(endpoint, bearer("petko91"));
            // 403 is the admin page turning a player away before anything else.
            if (status != CLOSED && status != 403) answered.add(endpoint + " -> " + status);
        }
        assertThat(answered).as("answered a player while the site is closed").isEmpty();
    }

    @Test
    @DisplayName("nobody signed in gets the maintenance answer from every endpoint but the few that must stay")
    void aStrangerGetsNothing() throws Exception {
        List<String> answered = new ArrayList<>();
        for (Endpoint endpoint : endpoints()) {
            if (OPEN_TO_ALL.contains(endpoint.pattern())) continue;
            int status = status(endpoint, null);
            // 401 is the sign-in the client renews; it is never an answer.
            if (status != CLOSED && status != 401) answered.add(endpoint + " -> " + status);
        }
        assertThat(answered).as("answered a stranger while the site is closed").isEmpty();
    }

    @Test
    @DisplayName("an admin gets the admin page and nothing else: no friends, no profile change, no new game")
    void anAdminGetsTheAdminPageOnly() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (Endpoint endpoint : endpoints()) {
            if (OPEN_TO_ALL.contains(endpoint.pattern())) continue;
            if (endpoint.method() == HttpMethod.GET && endpoint.pattern().equals("/user/profile")) continue;
            boolean admin = endpoint.pattern().startsWith("/admin");
            boolean refused = status(endpoint, bearer("boss")) == CLOSED;
            if (admin == refused) wrong.add(endpoint + (admin ? " refused" : " answered"));
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("the e-mail confirmation link leads to the site, and stays good for later")
    void theConfirmationLinkWaits() throws Exception {
        mvc.perform(get("/auth/confirm-email").param("token", UUID.randomUUID().toString()))
                .andExpect(result -> assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("https://deck.bg"));
    }

    private int status(Endpoint endpoint, String bearer) throws Exception {
        MockHttpServletRequestBuilder call = request(endpoint.method(), endpoint.example())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}");
        if (bearer != null) call.header("Authorization", bearer);
        return mvc.perform(call).andReturn().getResponse().getStatus();
    }

    /** Every endpoint the server maps, one per method and path. */
    private List<Endpoint> endpoints() {
        List<Endpoint> all = new ArrayList<>();
        for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
            for (String pattern : info.getPatternValues()) {
                for (RequestMethod method : methods.isEmpty() ? Set.of(RequestMethod.GET) : methods) {
                    all.add(new Endpoint(method.asHttpMethod(), pattern));
                }
            }
        }
        assertThat(all).as("the server's endpoints").hasSizeGreaterThan(50);
        return all;
    }

    private void account(String username, String email, Role role) {
        accounts.findByUsername(username).ifPresent(accounts::delete);
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword("not-a-real-hash");
        user.setRole(role);
        user.setIsEmailConfirmed(true);
        accounts.save(user);
    }

    private String bearer(String username) {
        return "Bearer " + jwt.generateToken(accounts.findByUsername(username).orElseThrow());
    }
}
