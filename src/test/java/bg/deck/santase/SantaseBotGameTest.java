package bg.deck.santase;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.scheduler.DeadlineTimer;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.ReactionService;
import bg.deck.common.service.GuestService;
import bg.deck.common.service.UserAccountService;
import bg.deck.common.service.WebSocketService;
import bg.deck.santase.bot.SantaseBotConstants;
import bg.deck.santase.bot.SantaseBotGames;
import bg.deck.santase.bot.SantaseBotMemory;
import bg.deck.santase.bot.SantaseBotMoves;
import bg.deck.santase.enums.Suit;
import bg.deck.santase.model.Card;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.repository.SantasePlayerStatsRepository;
import bg.deck.santase.service.SantaseDealService;
import bg.deck.santase.service.SantaseSeatService;
import bg.deck.santase.service.SantaseService;
import bg.deck.santase.service.SantaseStatsService;
import bg.deck.santase.service.SantaseTableService;
import bg.deck.santase.service.SantaseTurnTimer;
import bg.deck.santase.service.WebSocketUtilService;
import jakarta.persistence.EntityManager;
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
 * Whole сантасе games against the computer, through the same service methods a
 * player's requests go through: the player's cards picked at random from what
 * the rules allow - saying 66 when it has it, and now and then closing the
 * deck - the computer's by {@link SantaseBotMoves}, one action at a time.
 */
@DisplayName("A сантасе game against the computer")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OpenStartGate.class, SantaseService.class, SantaseTableService.class, SantaseSeatService.class, SantaseDealService.class,
        SantaseTurnTimer.class, SantaseStatsService.class, SantaseBotMoves.class, SantaseBotGames.class,
        SantaseBotMemory.class})
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:santasebot;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class SantaseBotGameTest {

    private static final int ACTION_LIMIT = 20_000;
    private static final int GAMES = 6;

    @MockitoBean private DeadlineTimer deadlineTimer;
    @MockitoBean private WebSocketService webSocketService;
    @MockitoBean private WebSocketUtilService webSocketUtilService;
    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private ReactionService reactionService;
    @MockitoBean private UserAccountService userAccountService;
    @MockitoBean private GuestService guestService;

    @Autowired private SantaseBotGames botGames;
    @Autowired private SantaseBotMoves moves;
    @Autowired private SantaseService santaseService;
    @Autowired private SantaseTableService tables;
    @Autowired private SantasePlayerStatsRepository records;
    @Autowired private EntityManager entityManager;

    @Test
    @DisplayName("is played to the end, and the computer beats a player who plays at random")
    void playedToTheEnd() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);
        Random random = new Random(11);
        int computerWins = 0;

        for (int g = 0; g < GAMES; g++) {
            String name = "petko" + g;
            botGames.start(name, false);
            SantaseGame started = tables.findGameByUsername(name);
            UUID id = started.getId();
            SantaseSeat player = started.getPlayerByUsername(name);
            SantaseSeat computer = started.getOpponent(player);
            assertThat(computer.isBot()).isTrue();
            assertThat(computer.getUsername()).isIn(SantaseBotConstants.NAMES);
            assertThat(started.isFriendly()).as("practice against the computer does not count").isTrue();

            for (int action = 0; action < ACTION_LIMIT; action++) {
                SantaseGame game = tables.findGameById(id).orElseThrow();
                if (game.getWinner() != null) {
                    break;
                }
                if (moves.mustAct(id)) {
                    moves.step(id);
                } else if (game.getState().isInTurn(player)) {
                    playOneAction(game, player, random);
                } else {
                    fail("nobody can act at action %d", action);
                }
                // Written after every action, as the server writes after every
                // request: a whole game held back and written at once is not
                // something the real table ever does.
                entityManager.flush();
            }

            SantaseGame finished = tables.findGameById(id).orElseThrow();
            assertThat(finished.getWinner()).as("game %d ends", g).isNotNull();
            assertThat(finished.getSurrenderPlayer()).as("nobody gave up").isNull();
            if (finished.getWinner().isBot()) {
                computerWins++;
            }
        }

        assertThat(computerWins).as("games the computer won of %d", GAMES).isGreaterThanOrEqualTo(GAMES - 1);
        assertThat(records.findAll()).as("no record is written for practice").isEmpty();
    }

    @Test
    @DisplayName("is ranked only for a player who has searched for a while")
    void rankedOnlyAfterAWait() {
        when(userAccountService.existsByUsername(anyString())).thenReturn(true);

        assertThatThrownBy(() -> botGames.start("petko91", true))
                .as("not searching at all").isInstanceOf(BadRequestException.class);
        assertThat(tables.findAllActiveGames()).isEmpty();
    }

    /** The player's next action, as a careless player at the screen would take it. */
    private void playOneAction(SantaseGame game, SantaseSeat player, Random random) {
        SantaseGameState state = game.getState();
        if (state.isAwaitingCut()) {
            santaseService.cutFor(game, player, 2 + random.nextInt(20));
            return;
        }
        boolean leading = state.getFirstTurnPlayer().equals(player);
        if (leading && player.getScore() >= 66) {
            santaseService.finishDealFor(game, player);
            return;
        }
        int deck = state.getDeck().size();
        if (leading && deck > 2 && deck != 12 && random.nextInt(10) == 0) {
            santaseService.closeDeckFor(game, player);
            return;
        }
        List<Card> allowed = leading ? player.getHand() : allowedAnswers(game, player);
        Card card = allowed.get(random.nextInt(allowed.size()));
        santaseService.playCardFor(game, player, card.getId());
    }

    /** What the rules allow in answer to the card led. */
    private static List<Card> allowedAnswers(SantaseGame game, SantaseSeat player) {
        List<Card> hand = player.getHand();
        if (!game.getState().getDeck().isEmpty()) {
            return hand;
        }
        Card led = game.getOpponent(player).getPlayedCard();
        List<Card> sameSuit = hand.stream().filter(c -> c.getSuit() == led.getSuit()).toList();
        if (!sameSuit.isEmpty()) {
            List<Card> higher = sameSuit.stream().filter(c -> c.getPoints() > led.getPoints()).toList();
            return higher.isEmpty() ? sameSuit : higher;
        }
        Suit trump = game.getState().getTrumpCard().getSuit();
        if (led.getSuit() == trump) {
            return hand;
        }
        List<Card> trumps = hand.stream().filter(c -> c.getSuit() == trump).toList();
        return trumps.isEmpty() ? hand : trumps;
    }
}
