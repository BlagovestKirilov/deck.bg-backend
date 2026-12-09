package bg.deck.belot;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.belot.config.BelotProperties;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.model.BelotSeat;
import bg.deck.belot.service.BelotDealService;
import bg.deck.belot.service.BelotMatchmakingService;
import bg.deck.belot.service.BelotPlayService;
import bg.deck.belot.service.BelotPlayerService;
import bg.deck.belot.service.BelotSeedService;
import bg.deck.belot.service.BelotService;
import bg.deck.belot.service.BelotStatsService;
import bg.deck.belot.service.BelotTableService;
import bg.deck.belot.service.BelotTableStarter;
import bg.deck.belot.service.BelotTurnService;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.model.dto.TableLineup;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.ReactionService;
import bg.deck.common.service.WebSocketService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("A friendly belot table of four friends")
@DataJpaTest
@EnableConfigurationProperties(BelotProperties.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OpenStartGate.class, BelotService.class, ReactionService.class, BelotTableService.class, BelotMatchmakingService.class,
        BelotDealService.class, BelotPlayService.class, BelotTurnService.class, BelotPlayerService.class,
        BelotSeedService.class, BelotStatsService.class})
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:belotfriendly;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class BelotFriendlyTableTest {

    private static final TableLineup LINEUP = new TableLineup("host", "partner", "lefty", "righty");

    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private WebSocketService webSocketService;

    @Autowired private BelotService belot;
    @Autowired private BelotTableService tables;

    @Test
    @DisplayName("seats the gatherer south, the partner north, the opponents west and east, and deals")
    void seatsTheFourAndDeals() {
        UUID id = new BelotTableStarter(belot).startFriendly(LINEUP);

        BelotGame table = tables.find(id).orElseThrow();
        assertTrue(table.isFriendly());
        assertEquals(BelotGameStatus.PLAYING, table.getStatus());
        Map<Seat, String> seats = table.getSeats().stream()
                .collect(Collectors.toMap(BelotSeat::getSeat, BelotSeat::getUsername));
        assertEquals(Map.of(Seat.SOUTH, "host", Seat.NORTH, "partner", Seat.WEST, "lefty", Seat.EAST, "righty"),
                seats);
        assertTrue(belot.sendState("partner").orElseThrow().friendly(), "the screen is told it does not count");
        assertTrue(belot.sendState("host").orElseThrow().dealNumber() != null, "the first hand is dealt");
    }

    @Test
    @DisplayName("is never offered to someone searching for a game")
    void matchmakingNeverSeatsAStranger() {
        UUID id = new BelotTableStarter(belot).startFriendly(LINEUP);

        belot.search("stranger");

        assertNotEquals(id, tables.tableOf("stranger").orElseThrow().getId());
    }

    @Test
    @DisplayName("is refused for all four when one of them already sits at a table")
    void refusedWhenOneIsBusy() {
        belot.search("lefty");

        assertThrows(BadRequestException.class, () -> new BelotTableStarter(belot).startFriendly(LINEUP));
        assertTrue(tables.tableOf("host").isEmpty(), "nobody was seated");
    }
}
