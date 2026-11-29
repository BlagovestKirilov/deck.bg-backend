package bg.deck.common.dashboard;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("/actuator/prometheus")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:metrics;DB_CLOSE_DELAY=-1;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class MetricsEndpointTest {

    @Autowired private WebApplicationContext context;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter security;

    @Test
    @DisplayName("is open without a token and carries every game's numbers, each one read")
    void servesTheDashboardsNumbers() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();

        String body = mvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("deck_players_online", "deck_accounts", "deck_friendships", "deck_challenges_total",
                "deck_friend_requests_today", "deck_accounts_active_today");
        for (String game : new String[]{"SANTASE", "TABLA", "BELOT"}) {
            assertThat(body).contains("deck_games_in_progress{application=\"deck\",game=\"" + game + "\"}");
            assertThat(body).contains("deck_players_searching{application=\"deck\",game=\"" + game + "\"}");
        }
        // A gauge whose query failed reads NaN.
        assertThat(body.lines().filter(line -> line.startsWith("deck_") && line.endsWith("NaN"))).isEmpty();
    }
}
