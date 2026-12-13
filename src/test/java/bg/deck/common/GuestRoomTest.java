package bg.deck.common;

import bg.deck.common.service.AvailabilityService;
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
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Guests cost nothing to make, so only so many guest games may be going at
 * once: past the ceiling a new one is turned away until one ends.
 */
@DisplayName("Room for guests")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "deck.guest.max-games=1",
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:guestroom;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class GuestRoomTest {

    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private WebSocketService webSocketService;

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;
    @Autowired private JsonMapper json;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test
    @DisplayName("past the ceiling a guest game waits (429) until one ends")
    void waitsForRoom() throws Exception {
        String first = newGuest();
        String second = newGuest();

        mvc.perform(post("/tabla/search-bot").param("ranked", "false").header("Authorization", first))
                .andExpect(status().isAccepted());

        mvc.perform(post("/santase/search-bot").param("ranked", "false").header("Authorization", second))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post("/belot/search-bot").param("fill", "false").header("Authorization", second))
                .andExpect(status().isTooManyRequests());
        // Still a refusal of its own kind, not a wait: a guest never plays for a rank.
        mvc.perform(post("/tabla/search-bot").param("ranked", "true").header("Authorization", second))
                .andExpect(status().isForbidden());

        mvc.perform(post("/tabla/surrender").header("Authorization", first)).andExpect(status().is2xxSuccessful());

        mvc.perform(post("/santase/search-bot").param("ranked", "false").header("Authorization", second))
                .andExpect(status().isAccepted());
    }

    private String newGuest() throws Exception {
        String body = mvc.perform(post("/auth/guest").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("token").asText();
    }
}
