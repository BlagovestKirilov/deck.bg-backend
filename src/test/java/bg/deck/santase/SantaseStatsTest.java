package bg.deck.santase;

import bg.deck.common.constant.Constants;
import bg.deck.common.constant.RankingConstants;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.util.Elo;
import bg.deck.santase.model.SantasePlayerStats;
import bg.deck.santase.repository.SantasePlayerStatsRepository;
import bg.deck.santase.service.SantaseStatsService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Santase's records, in santase's own schema.
 *
 * <p>Kept by username, made on a player's first result rather than at
 * registration, and let go of when the account is deleted.
 */
@DisplayName("Santase records")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(SantaseStatsService.class)
@TestPropertySource(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:santasestats;INIT=CREATE SCHEMA IF NOT EXISTS belot\\\\;CREATE SCHEMA IF NOT EXISTS santase\\\\;CREATE SCHEMA IF NOT EXISTS tabla",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
})
class SantaseStatsTest {

    @Autowired private SantaseStatsService stats;
    @Autowired private SantasePlayerStatsRepository records;
    @Autowired private EntityManager entityManager;

    @Test
    @DisplayName("the table is santase's own, in the santase schema")
    @SuppressWarnings("unchecked")
    void theTableIsInTheSantaseSchema() {
        List<String> tables = entityManager.createNativeQuery(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'SANTASE'").getResultList();
        assertThat(tables).contains("PLAYER_STATS");
    }

    @Test
    @DisplayName("a first result makes both records: the win, the loss and the rating moved each way")
    void aFirstResultMakesBothRecords() {
        stats.record(gameWonBy("petko91", "gosho"));
        flush();

        SantasePlayerStats winner = records.findByUsername("petko91").orElseThrow();
        SantasePlayerStats loser = records.findByUsername("gosho").orElseThrow();
        assertThat(winner.getWins()).isEqualTo(1);
        assertThat(winner.getLosses()).isZero();
        assertThat(loser.getLosses()).isEqualTo(1);
        assertThat(winner.getRating()).isEqualTo(1500 + Elo.delta(1500, 1500, true, 1));
        assertThat(loser.getRating()).isEqualTo(1500 + Elo.delta(1500, 1500, false, 1));
    }

    @Test
    @DisplayName("a game between friends, from a challenge, writes no record and moves no rating")
    void aFriendlyGameCountsForNeither() {
        SantaseGame game = gameWonBy("petko91", "gosho");
        game.setFriendly(true);

        stats.record(game);
        flush();

        assertThat(records.count()).isZero();
    }

    @Test
    @DisplayName("a second result adds to the same record")
    void aSecondResultAddsUp() {
        stats.record(gameWonBy("petko91", "gosho"));
        stats.record(gameWonBy("gosho", "petko91"));
        flush();

        SantasePlayerStats petko = records.findByUsername("petko91").orElseThrow();
        assertThat(petko.getWins()).isEqualTo(1);
        assertThat(petko.getLosses()).isEqualTo(1);
        assertThat(records.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("a deleted account's seat is skipped, and the other player is still settled")
    void aDeletedSeatIsSkipped() {
        SantaseGame game = gameWonBy("petko91", "gosho");
        game.getOpponent(game.getWinner()).setUsername(Constants.DELETED_PLAYER);

        stats.record(game);
        flush();

        assertThat(records.findByUsername("petko91")).isPresent();
        assertThat(records.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("the profile reads a record without writing one")
    void viewWritesNothing() {
        GameStatsDTO fresh = stats.view("newcomer");

        assertThat(fresh.wins()).isZero();
        assertThat(fresh.losses()).isZero();
        assertThat(fresh.rank()).isEqualTo("UNRANKED");
        assertThat(records.count()).isZero();
    }

    @Test
    @DisplayName("a deleted account's record is let go of")
    void aDeletedAccountIsForgotten() {
        stats.record(gameWonBy("petko91", "gosho"));
        flush();

        stats.forget("petko91");
        flush();

        assertThat(records.findByUsername("petko91")).isEmpty();
        assertThat(records.findByUsername("gosho")).isPresent();
    }

    @Test
    @DisplayName("a ranked game against the computer moves only the person's record, against Silver")
    void aRankedGameAgainstTheComputer() {
        SantaseSeat person = seat("petko91");
        SantaseSeat computer = SantaseSeat.builder().username("Компютър").bot(true).build();
        setId(computer, UUID.randomUUID());
        SantaseGame game = SantaseGame.builder().firstPlayer(person).secondPlayer(computer).build();
        game.setWinner(computer, false);

        stats.record(game);
        flush();

        SantasePlayerStats mine = records.findByUsername("petko91").orElseThrow();
        assertThat(mine.getLosses()).isEqualTo(1);
        assertThat(mine.getRating()).as("a loss to Silver costs a new player a little")
                .isEqualTo(1500 + Elo.delta(1500, RankingConstants.BOT_RATING, false, 1));
        assertThat(records.findByUsername("Компютър")).as("the computer keeps no record").isEmpty();
    }

    private void flush() {
        entityManager.flush();
        entityManager.clear();
    }

    /** A finished game between two accounts, never saved: only the result is written. */
    static SantaseGame gameWonBy(String winner, String loser) {
        SantaseSeat won = seat(winner);
        SantaseSeat lost = seat(loser);
        SantaseGame game = SantaseGame.builder().firstPlayer(won).secondPlayer(lost).build();
        game.setWinner(won, false);
        return game;
    }

    private static SantaseSeat seat(String username) {
        SantaseSeat player = SantaseSeat.builder().username(username).build();
        // Entities compare by id, and two seats must not be equal.
        setId(player, UUID.randomUUID());
        return player;
    }

    private static void setId(Object entity, UUID id) {
        try {
            var field = Class.forName("bg.deck.common.model.base.BaseEntity").getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
