package bg.deck.belot.bot;

import bg.deck.common.scheduler.OpenStartGate;
import bg.deck.belot.config.BelotProperties;
import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Card;
import bg.deck.belot.enums.BelotDealStatus;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Team;
import bg.deck.belot.model.BelotDeal;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.model.BelotSeat;
import bg.deck.belot.repository.BelotPlayerStatsRepository;
import bg.deck.belot.service.BelotDealService;
import bg.deck.belot.service.BelotMatchmakingService;
import bg.deck.belot.service.BelotPlayService;
import bg.deck.belot.service.BelotPlayerService;
import bg.deck.belot.service.BelotSeedService;
import bg.deck.belot.service.BelotService;
import bg.deck.belot.service.BelotStatsService;
import bg.deck.belot.service.BelotTableService;
import bg.deck.belot.service.BelotTurnService;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.service.ReactionService;
import bg.deck.common.service.WebSocketService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;

/**
 * Whole belot games with the computer at the table, through the same service
 * methods a player's requests go through: the computers' turns by
 * {@link BelotBotMoves}, a person's by cards and calls picked at random from
 * what the rules allow.
 */
@DisplayName("A belot game with the computer at the table")
@DataJpaTest
@EnableConfigurationProperties(BelotProperties.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OpenStartGate.class, BelotService.class, ReactionService.class, BelotTableService.class, BelotMatchmakingService.class,
        BelotDealService.class, BelotPlayService.class, BelotTurnService.class, BelotPlayerService.class,
        BelotSeedService.class, BelotStatsService.class, BelotBotMoves.class})
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        // Played back to back here, with no screen to wait for.
        "deck.belot.trick-pause=PT0S",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:belotbot;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class BelotBotGameTest {

    private static final int ACTION_LIMIT = 40_000;

    @MockitoBean private AvailabilityService availabilityService;
    @MockitoBean private WebSocketService webSocketService;

    @Autowired private BelotService belot;
    @Autowired private BelotBotMoves moves;
    @Autowired private BelotTableService tables;
    @Autowired private BelotDealService deals;
    @Autowired private BelotPlayService plays;
    @Autowired private BelotTurnService turns;
    @Autowired private BelotPlayerStatsRepository records;
    @Autowired private EntityManager entityManager;

    @Test
    @DisplayName("practice: one player and three computers play a game to its end, and it counts for nobody")
    void practiceIsPlayedToTheEnd() {
        belot.searchWithComputers("petko91", false, BelotBotConstants.shuffledNames());
        BelotGame table = tables.tableOf("petko91").orElseThrow();

        assertThat(table.isFriendly()).as("a table with a computer does not count").isTrue();
        assertThat(table.getStatus()).isEqualTo(BelotGameStatus.PLAYING);
        List<BelotSeat> computers = table.getSeats().stream().filter(BelotSeat::isBot).toList();
        assertThat(computers).hasSize(3);
        assertThat(computers).extracting(BelotSeat::getUsername).doesNotHaveDuplicates()
                .allMatch(BelotBotConstants.NAMES::contains);
        assertThat(table.seatOf("petko91").orElseThrow().getSeat()).isEqualTo(Seat.SOUTH);

        playOut(table.getId(), new Random(5), Team.NORTH_SOUTH, false);

        BelotGame finished = tables.find(table.getId()).orElseThrow();
        assertThat(finished.getStatus()).isEqualTo(BelotGameStatus.FINISHED);
        assertThat(finished.getForfeit()).as("nobody ran out of time or gave up").isNull();
        assertThat(finished.getSeats()).as("no computer ever missed a turn")
                .allMatch(seat -> seat.getMissedTurns() == 0);
        assertThat(records.findAll()).as("no record is written").isEmpty();
    }

    @Test
    @DisplayName("filling: once everyone at a waiting table says yes, its free seats are taken by computers, and the game starts")
    void waitingTableIsFilled() {
        belot.search("petko91");
        belot.search("gosho");
        hasWaited("petko91");
        belot.searchWithComputers("gosho", true, BelotBotConstants.shuffledNames());

        BelotGame waiting = tables.tableOf("petko91").orElseThrow();
        assertThat(waiting.getStatus()).as("one yes of two fills nothing").isEqualTo(BelotGameStatus.WAITING);
        assertThat(waiting.getSeats()).hasSize(2).noneMatch(BelotSeat::isBot);
        assertThat(deals.current(waiting)).as("nothing is dealt").isEmpty();

        belot.searchWithComputers("petko91", true, BelotBotConstants.shuffledNames());

        BelotGame table = tables.tableOf("petko91").orElseThrow();
        assertThat(table.getStatus()).isEqualTo(BelotGameStatus.PLAYING);
        assertThat(table.isFriendly()).as("it counts for the rank").isFalse();
        assertThat(table.getSeats()).hasSize(4);
        assertThat(table.getSeats().stream().filter(BelotSeat::isBot)).hasSize(2);
        assertThat(tables.tableOf("gosho").orElseThrow().getId()).isEqualTo(table.getId());
        assertThat(deals.current(table)).as("the first hand is dealt").isPresent();
    }

    @Test
    @DisplayName("filling: a filled table counts for the person at it, and the computers keep no record")
    void aFilledTableCounts() {
        belot.search("vesko");
        hasWaited("vesko");
        belot.searchWithComputers("vesko", true, BelotBotConstants.shuffledNames());
        UUID id = tables.tableOf("vesko").orElseThrow().getId();

        playOut(id, new Random(5), Team.NORTH_SOUTH, false);

        BelotGame finished = tables.find(id).orElseThrow();
        boolean won = finished.getWinnerTeam() == finished.seatOf("vesko").orElseThrow().team();
        assertThat(records.findAll()).singleElement().satisfies(record -> {
            assertThat(record.getUsername()).isEqualTo("vesko");
            assertThat(record.getWins()).isEqualTo(won ? 1 : 0);
            assertThat(record.getLosses()).isEqualTo(won ? 0 : 1);
        });
    }

    @Test
    @DisplayName("filling: refused before the table has really waited for people")
    void notBeforeWaiting() {
        belot.search("rosen");

        assertThatThrownBy(() -> belot.searchWithComputers("rosen", true, BelotBotConstants.shuffledNames()))
                .isInstanceOf(BadRequestException.class);

        BelotGame table = tables.tableOf("rosen").orElseThrow();
        assertThat(table.getStatus()).isEqualTo(BelotGameStatus.WAITING);
        assertThat(table.getSeats()).singleElement().matches(seat -> !seat.isWantsComputers());
    }

    @Test
    @DisplayName("filling: one who sits down after a yes has to say yes too")
    void aNewcomerIsAskedToo() {
        belot.search("mitko");
        belot.search("ivo");
        hasWaited("mitko");
        belot.searchWithComputers("mitko", true, BelotBotConstants.shuffledNames());
        belot.search("dimo");
        belot.searchWithComputers("ivo", true, BelotBotConstants.shuffledNames());

        BelotGame waiting = tables.tableOf("mitko").orElseThrow();
        assertThat(waiting.getStatus()).as("dimo has not said yes").isEqualTo(BelotGameStatus.WAITING);
        assertThat(waiting.getSeats()).hasSize(3);

        belot.searchWithComputers("dimo", true, BelotBotConstants.shuffledNames());
        assertThat(tables.tableOf("mitko").orElseThrow().getStatus()).isEqualTo(BelotGameStatus.PLAYING);
    }

    @Test
    @DisplayName("filling: when the one who had not said yes gets up, the rest start with computers")
    void theHoldoutLeaving() {
        belot.search("stoyan");
        belot.search("pesho");
        hasWaited("stoyan");
        belot.searchWithComputers("stoyan", true, BelotBotConstants.shuffledNames());
        belot.leave("pesho");

        BelotGame table = tables.tableOf("stoyan").orElseThrow();
        assertThat(table.getStatus()).isEqualTo(BelotGameStatus.PLAYING);
        assertThat(table.isFriendly()).isFalse();
        assertThat(table.getSeats().stream().filter(BelotSeat::isBot)).hasSize(3);
        assertThat(tables.tableOf("pesho")).isEmpty();
        assertThat(deals.current(table)).as("the first hand is dealt").isPresent();
    }

    @Test
    @DisplayName("filling: a table four people fill is ranked, whatever was said before")
    void fourPeopleAfterAYes() {
        belot.search("n1");
        belot.search("n2");
        hasWaited("n1");
        belot.searchWithComputers("n1", true, BelotBotConstants.shuffledNames());
        List.of("n3", "n4").forEach(belot::search);

        BelotGame table = tables.tableOf("n1").orElseThrow();
        assertThat(table.getStatus()).isEqualTo(BelotGameStatus.PLAYING);
        assertThat(table.isFriendly()).isFalse();
        assertThat(table.getSeats()).noneMatch(BelotSeat::isBot).noneMatch(BelotSeat::isWantsComputers);
    }

    @Test
    @DisplayName("a pair of computers beats a pair that plays at random")
    void beatsRandomPlay() {
        int games = 8;
        int wins = 0;
        Random random = new Random(21);
        for (int g = 0; g < games; g++) {
            List<String> four = List.of("a" + g, "b" + g, "c" + g, "d" + g);
            four.forEach(belot::search);
            BelotGame table = tables.tableOf(four.getFirst()).orElseThrow();
            // North and south by the computer's rules, east and west at random.
            playOut(table.getId(), random, Team.NORTH_SOUTH, true);
            if (tables.find(table.getId()).orElseThrow().getWinnerTeam() == Team.NORTH_SOUTH) {
                wins++;
            }
        }
        assertThat(wins).as("games won of %d", games).isGreaterThanOrEqualTo(games * 3 / 4);
    }

    /** The table this player waits at, as if it had been opened long enough ago to be filled. */
    private void hasWaited(String username) {
        UUID id = tables.tableOf(username).orElseThrow().getId();
        entityManager.flush();
        entityManager.createQuery("update BelotGame game set game.createdAt = :then where game.id = :id")
                .setParameter("then", Instant.now().minus(BelotBotConstants.FILL_AFTER).minusSeconds(1))
                .setParameter("id", id)
                .executeUpdate();
        entityManager.clear();
    }

    /**
     * Plays a table to the end of its game. Computer seats are played by
     * {@link BelotBotMoves}; of the people's seats, those of {@code byRules}
     * by the computer's own rules when {@code all} is set, the rest at random.
     */
    private void playOut(UUID tableId, Random random, Team byRules, boolean all) {
        for (int action = 0; action < ACTION_LIMIT; action++) {
            BelotGame table = tables.find(tableId).orElseThrow();
            if (table.getStatus() == BelotGameStatus.FINISHED) {
                return;
            }
            if (moves.waitBeforeActing(tableId).isPresent()) {
                moves.step(tableId);
            } else {
                BelotDeal deal = deals.current(table).orElseThrow();
                Seat seat = turns.toAct(deal).orElseThrow();
                if (deal.isAwaitingCut()) {
                    belot.cutFor(table, deal, seat, 8 + random.nextInt(16));
                } else if (all && Team.of(seat) == byRules) {
                    BelotBotView view = moves.viewOf(table, deal, seat);
                    assertThat(view.said()).as("it hears the kind of what is announced, and no card of it")
                            .allMatch(said -> (said.kind() == DeclarationKind.BELOTE) == (said.suit() != null));
                    if (deal.getStatus() == BelotDealStatus.BIDDING) {
                        belot.bidFor(table, deal, BelotBotBidding.choose(view));
                    } else {
                        belot.playFor(table, deal, seat, BelotBotPlay.choose(view), null, null);
                    }
                } else if (deal.getStatus() == BelotDealStatus.BIDDING) {
                    List<BidAction> legal = deal.bidding().legalActions();
                    // Mostly a pass, as a table mostly passes; sometimes anything allowed.
                    BidAction said = random.nextInt(4) == 0 ? legal.get(random.nextInt(legal.size())) : legal.getFirst();
                    belot.bidFor(table, deal, said);
                } else {
                    List<Card> legal = plays.legalFor(table, deal, seat);
                    belot.playFor(table, deal, seat, legal.get(random.nextInt(legal.size())), null, null);
                }
            }
            // Written after every action, as the server writes after every request.
            entityManager.flush();
        }
        fail("the game did not end in %d actions", ACTION_LIMIT);
    }
}
