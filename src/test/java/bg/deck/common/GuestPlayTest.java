package bg.deck.common;

import bg.deck.common.model.GuestGame;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.GuestPlayService;
import bg.deck.common.service.JwtService;
import bg.deck.common.service.WebSocketService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A guest plays the computer, and nothing else: never a search for people,
 * never a game that counts, nothing that belongs to an account. Each game a
 * guest plays is counted, started and finished.
 */
@DisplayName("Guest play")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:guestplay;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class GuestPlayTest {

    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private WebSocketService webSocketService;

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;
    @Autowired private GuestPlayService guestGames;
    @Autowired private JwtService jwt;
    @Autowired private JsonMapper json;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    @DisplayName("a guest gets a made-up name, Cyrillic so no account can have it, and a session")
    void startsAsAGuest() throws Exception {
        JsonNode guest = newGuest();
        assertThat(guest.get("username").asText()).startsWith("Гост");
        assertThat(guest.get("token").asText()).isNotBlank();
        assertThat(guest.get("refreshToken").asText()).isNotBlank();
    }

    @Test
    @DisplayName("a guest plays the computer, and the game is counted: started, then finished")
    void playsTheComputerAndIsCounted() throws Exception {
        JsonNode guest = newGuest();
        String name = guest.get("username").asText();
        String bearer = "Bearer " + guest.get("token").asText();

        mvc.perform(post("/tabla/search-bot").param("ranked", "false").header("Authorization", bearer))
                .andExpect(status().isAccepted());
        List<GuestGame> started = guestGames.gamesOf(name);
        assertThat(started).hasSize(1);
        assertThat(started.getFirst().getGame()).isEqualTo("TABLA");
        assertThat(started.getFirst().getFinishedAt()).isNull();

        mvc.perform(post("/tabla/surrender").header("Authorization", bearer)).andExpect(status().is2xxSuccessful());
        assertThat(guestGames.gamesOf(name)).singleElement()
                .satisfies(game -> assertThat(game.getFinishedAt()).isNotNull());
    }

    @Test
    @DisplayName("every game against the computer is open to a guest")
    void everyGame() throws Exception {
        String bearer = "Bearer " + newGuest().get("token").asText();
        mvc.perform(post("/santase/search-bot").param("ranked", "false").header("Authorization", bearer))
                .andExpect(status().isAccepted());

        String other = "Bearer " + newGuest().get("token").asText();
        mvc.perform(post("/belot/search-bot").param("fill", "false").header("Authorization", other))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("people, ranks and everything of an account are refused to a guest")
    void refused() throws Exception {
        String bearer = "Bearer " + newGuest().get("token").asText();
        for (String path : List.of("/santase/search", "/tabla/search", "/belot/search")) {
            mvc.perform(post(path).header("Authorization", bearer)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/santase/search-bot").param("ranked", "true").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(post("/tabla/search-bot").param("ranked", "true").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(post("/belot/search-bot").param("fill", "true").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        mvc.perform(get("/belot/profile").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/user/profile").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/friends").header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/maintenance").header("Authorization", bearer)).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a guest's session is refreshed like anyone's")
    void refreshes() throws Exception {
        JsonNode guest = newGuest();
        String body = mvc.perform(post("/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + guest.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(body).get("username").asText()).isEqualTo(guest.get("username").asText());
    }

    @Test
    @DisplayName("a guest's token for a guest that was never made opens nothing")
    void unknownGuest() throws Exception {
        String forged = "Bearer " + jwt.generateGuestToken("Гост0000");
        mvc.perform(get("/tabla/active").header("Authorization", forged)).andExpect(status().isUnauthorized());
    }

    private JsonNode newGuest() throws Exception {
        String body = mvc.perform(post("/auth/guest").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"language\":\"en\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }
}
