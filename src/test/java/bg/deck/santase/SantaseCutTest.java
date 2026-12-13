package bg.deck.santase;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.scheduler.DeadlineTimer;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.ReactionService;
import bg.deck.common.service.GuestService;
import bg.deck.common.service.UserAccountService;
import bg.deck.common.service.WebSocketService;
import bg.deck.santase.exception.NotInTurnException;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.service.SantaseDealService;
import bg.deck.santase.service.SantaseSeatService;
import bg.deck.santase.service.SantaseService;
import bg.deck.santase.service.SantaseStatsService;
import bg.deck.santase.service.SantaseTableService;
import bg.deck.santase.service.SantaseTurnTimer;
import bg.deck.santase.service.WebSocketUtilService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** Every сантасе deal waits for its cut: by the player who leads it, before anything is played. */
@DisplayName("The cut of a сантасе deal")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OpenStartGate.class, SantaseService.class, SantaseTableService.class, SantaseSeatService.class, SantaseDealService.class,
        SantaseTurnTimer.class, SantaseStatsService.class})
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:santasecut;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class SantaseCutTest {

    @MockitoBean private DeadlineTimer deadlineTimer;
    @MockitoBean private WebSocketService webSocketService;
    @MockitoBean private WebSocketUtilService webSocketUtilService;
    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private ReactionService reactionService;
    @MockitoBean private UserAccountService userAccountService;
    @MockitoBean private GuestService guestService;

    @Autowired private SantaseService santaseService;
    @Autowired private SantaseDealService deals;
    @Autowired private SantaseSeatService seats;

    @BeforeEach
    void accounts() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);
    }

    @Test
    @DisplayName("a new game waits for the leader's cut, and nothing is played before it")
    void waitsForTheCut() {
        SantaseGame game = newGame("petko", "gosho");
        SantaseGameState state = game.getState();
        SantaseSeat leader = state.getInTurnPlayer();
        SantaseSeat dealer = game.getOpponent(leader);

        assertThat(state.isAwaitingCut()).isTrue();
        assertThat(state.getDealNumber()).isEqualTo(1);
        assertThat(state.getFirstTurnPlayer()).as("whoever cuts leads").isEqualTo(leader);
        assertThat(Duration.between(Instant.now(), state.getNextMoveTime()).toSeconds())
                .as("the cutter's time").isLessThanOrEqualTo(SantaseGameState.CUT_SECONDS);

        assertThatThrownBy(() -> santaseService.playCardFor(game, leader, leader.getHand().getFirst().getId()))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> santaseService.cutFor(game, dealer, 10))
                .as("the dealer does not cut").isInstanceOf(NotInTurnException.class);

        santaseService.cutFor(game, leader, 10);

        assertThat(state.isAwaitingCut()).isFalse();
        assertThat(state.getCutAt()).isEqualTo(10);
        assertThat(Duration.between(Instant.now(), state.getNextMoveTime()).toSeconds())
                .as("the deal is played out before the leader's clock")
                .isGreaterThan(SantaseGameState.TURN_SECONDS);
        assertThatThrownBy(() -> santaseService.cutFor(game, leader, 5))
                .as("one cut a deal").isInstanceOf(BadRequestException.class);

        santaseService.playCardFor(game, leader, leader.getHand().getFirst().getId());
        assertThat(leader.getPlayedCard()).isNotNull();
    }

    @Test
    @DisplayName("a cut not made in time is made for the cutter")
    void cutForTheAbsent() {
        SantaseGame game = newGame("petko", "gosho");

        deals.cutForAbsent(game.getId());

        assertThat(game.getState().isAwaitingCut()).isFalse();
        assertThat(game.getState().getCutAt()).isBetween(2, SantaseGameState.DECK_SIZE - 2);
    }

    @Test
    @DisplayName("who cuts and leads the first deal is drawn by lot")
    void firstDealByLot() {
        Set<String> leaders = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            SantaseGame game = newGame("first" + i, "second" + i);
            leaders.add(game.getState().getInTurnPlayer().equals(game.getFirstPlayer()) ? "first" : "second");
        }
        assertThat(leaders).containsExactlyInAnyOrder("first", "second");
    }

    @Test
    @DisplayName("the loser of a deal cuts and leads the next")
    void loserCutsNext() {
        SantaseGame game = newGame("petko", "gosho");
        SantaseSeat winner = game.getFirstPlayer();

        deals.prepareNewState(game, winner);

        assertThat(game.getState().isAwaitingCut()).isTrue();
        assertThat(game.getState().getDealNumber()).isEqualTo(2);
        assertThat(game.getState().getInTurnPlayer()).isEqualTo(game.getSecondPlayer());
    }

    private SantaseGame newGame(String one, String two) {
        return deals.startGame(seats.newSeatFor(one), seats.newSeatFor(two), true);
    }
}
