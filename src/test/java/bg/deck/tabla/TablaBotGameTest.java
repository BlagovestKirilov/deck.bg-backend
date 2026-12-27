package bg.deck.tabla;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.scheduler.DeadlineTimer;
import bg.deck.common.service.ReactionService;
import bg.deck.common.service.GuestService;
import bg.deck.common.service.UserAccountService;
import bg.deck.common.service.WebSocketService;
import bg.deck.tabla.bot.TablaBotConstants;
import bg.deck.tabla.bot.TablaBotGames;
import bg.deck.tabla.bot.TablaBotMoves;
import bg.deck.tabla.engine.BoardState;
import bg.deck.tabla.engine.Dice;
import bg.deck.tabla.engine.Hop;
import bg.deck.tabla.model.TablaGame;
import bg.deck.tabla.model.TablaGameState;
import bg.deck.tabla.model.TablaSeat;
import bg.deck.tabla.model.response.TablaStateResponse;
import bg.deck.tabla.repository.TablaPlayerStatsRepository;
import bg.deck.tabla.service.TablaDiceService;
import bg.deck.tabla.service.TablaSeatService;
import bg.deck.tabla.service.TablaService;
import bg.deck.tabla.service.TablaStatsService;
import bg.deck.tabla.service.TablaTurnTimer;
import bg.deck.tabla.service.TablaUtilService;
import bg.deck.common.exception.BadRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * A whole табла game against the computer, through the same service methods a
 * player's requests go through: the player's moves picked at random, the
 * computer's by {@link TablaBotMoves}, one action at a time.
 */
@DisplayName("A табла game against the computer")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OpenStartGate.class, TablaService.class, TablaUtilService.class, TablaDiceService.class, TablaSeatService.class,
        TablaTurnTimer.class, TablaStatsService.class, TablaBotMoves.class, TablaBotGames.class})
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:tablabot;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class TablaBotGameTest {

    private static final int ACTION_LIMIT = 20_000;

    @MockitoBean private DeadlineTimer deadlineTimer;
    @MockitoBean private WebSocketService webSocketService;
    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private ReactionService reactionService;
    @MockitoBean private UserAccountService userAccountService;
    @MockitoBean private GuestService guestService;

    @Autowired private TablaBotGames botGames;
    @Autowired private TablaBotMoves moves;
    @Autowired private TablaService tablaService;
    @Autowired private TablaUtilService tabla;
    @Autowired private TablaPlayerStatsRepository records;

    @Test
    @DisplayName("is played to the end, marks the computer on the player's board, and counts for nobody")
    void playedToTheEnd() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);
        botGames.start("petko91", false);

        TablaGame started = tabla.findAllActiveGames().getFirst();
        UUID id = started.getId();
        TablaSeat player = started.getPlayerByUsername("petko91");
        TablaSeat computer = started.getOpponent(player);
        assertThat(computer.isBot()).isTrue();
        assertThat(computer.getUsername()).isIn(TablaBotConstants.NAMES);
        assertThat(started.isFriendly()).as("practice against the computer does not count").isTrue();
        assertThat(tabla.buildState(started, "petko91").opponentBot()).isTrue();

        Random random = new Random(11);
        for (int action = 0; action < ACTION_LIMIT; action++) {
            TablaGame game = tabla.findGameById(id).orElseThrow();
            if (game.getWinner() != null) {
                break;
            }
            if (moves.mustAct(id)) {
                moves.step(id);
            } else if (tabla.mustAct(game, player)) {
                playOneAction(game, player, random);
            } else {
                fail("nobody can act at action %d", action);
            }
        }

        TablaGame finished = tabla.findGameById(id).orElseThrow();
        assertThat(finished.getWinner()).as("the game ends").isNotNull();
        assertThat(records.findAll()).as("no record is written for a friendly game").isEmpty();
    }

    @Test
    @DisplayName("is won by the last checker off, with nothing to confirm - and no other turn is")
    void lastCheckerWins() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);
        botGames.start("petko91", false);
        TablaGame game = tabla.findAllActiveGames().getFirst();
        TablaSeat player = game.getPlayerByUsername("petko91");
        TablaSeat computer = game.getOpponent(player);
        boolean white = player.equals(game.getFirstPlayer());

        // Two checkers left on the player's one-point, the computer's far away.
        int[] points = new int[BoardState.POINTS + 1];
        points[white ? 1 : 24] = white ? 2 : -2;
        points[white ? 24 : 1] = white ? -2 : 2;
        TablaGameState state = game.getState();
        state.setTurnIndex(40);
        state.setInTurnPlayer(player);
        state.setBoardState(new BoardState(points, 0, 0, 13, 13));
        tabla.placeDice(game, player, new Dice(6, 5));

        tablaService.moveFor(game, player, 1, 6);
        assertThat(game.getWinner()).as("one checker is still on the board").isNull();

        tablaService.moveFor(game, player, 1, 5);
        assertThat(game.getWinner()).isEqualTo(player);
        for (TablaSeat seat : List.of(player, computer)) {
            TablaStateResponse seen = tabla.buildState(game, seat.getUsername());
            assertThat(seen.winnerUsername()).isEqualTo("petko91");
            assertThat(seen.surrenderPlayerUsername()).isNull();
            assertThat(seen.mustConfirm()).isFalse();
            assertThat(seen.pendingHops()).as("the last checker is seen going off").hasSize(2);
        }
    }

    @Test
    @DisplayName("is ranked only for a player who has searched for a while")
    void rankedOnlyAfterAWait() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);

        assertThatThrownBy(() -> botGames.start("petko91", true))
                .as("not searching at all").isInstanceOf(BadRequestException.class);
        assertThat(tabla.findAllActiveGames()).isEmpty();
    }

    /** The player's next action, as the screen would send it. */
    private void playOneAction(TablaGame game, TablaSeat player, Random random) {
        TablaGameState state = game.getState();
        if (tabla.isOpening(game)) {
            tablaService.openingThrowFor(game, player);
        } else if (!state.isRolled()) {
            tablaService.rollFor(game, player);
        } else if (state.usedDiceCount() < state.getMaxDiceUsable()) {
            List<Hop> legal = tabla.legalHops(game, player);
            Hop hop = legal.get(random.nextInt(legal.size()));
            tablaService.moveFor(game, player, hop.from(), hop.die());
        } else {
            tablaService.confirmFor(game, player);
        }
    }
}
