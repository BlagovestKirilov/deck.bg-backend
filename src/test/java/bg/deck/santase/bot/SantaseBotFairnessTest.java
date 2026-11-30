package bg.deck.santase.bot;

import bg.deck.santase.enums.Rank;
import bg.deck.santase.enums.Suit;
import bg.deck.santase.model.Card;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.model.event.SantaseCardShown;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The computer plays by what a player at the table can know: its own cards,
 * the cards played, the trump card face up, and the cards the opponent has
 * shown. Two tables that differ only in cards nobody can see must look the
 * same to it.
 */
@DisplayName("The computer does not see hidden cards")
class SantaseBotFairnessTest {

    private static final UUID GAME = UUID.randomUUID();

    @Test
    @DisplayName("which unseen cards are in the opponent's hand and which in the deck changes nothing it sees")
    void hiddenCardsDoNotMatter() {
        SantaseBotMemory memory = new SantaseBotMemory();
        List<String> mine = List.of("9S", "JC", "QD", "KD", "TH", "AC");
        String trump = "JS";

        SantaseGame one = table(mine, List.of("AH", "KH", "QH", "9C", "TC", "AD"),
                List.of("9H", "JH", "TS", "KS", "AS", "QS", "9D", "JD", "TD", "QC", "KC", trump));
        SantaseGame two = table(mine, List.of("9H", "JH", "TS", "KS", "AS", "QS"),
                List.of("AH", "KH", "QH", "9C", "TC", "AD", "9D", "JD", "TD", "QC", "KC", trump));

        SantaseBotMoves moves = new SantaseBotMoves(null, null, memory);
        SantaseBotView seenAtOne = moves.viewOf(one, one.getSecondPlayer());
        SantaseBotView seenAtTwo = moves.viewOf(two, two.getSecondPlayer());

        assertThat(seenAtOne).isEqualTo(seenAtTwo);
        assertThat(Integer.bitCount(seenAtOne.unseen())).as("all it does not hold and the trump face up").isEqualTo(17);
    }

    @Test
    @DisplayName("the same with the deck closed: what was put aside and what they hold look alike")
    void closedDeckToo() {
        SantaseBotMemory memory = new SantaseBotMemory();
        List<String> mine = List.of("9S", "JC", "QD", "KD", "TH", "AC");

        SantaseGame one = table(mine, List.of("AH", "KH", "QH", "9C", "TC", "AD"), List.of());
        SantaseGame two = table(mine, List.of("9H", "JH", "TS", "KS", "AS", "QS"), List.of());
        for (SantaseGame game : List.of(one, two)) {
            game.getState().setTrumpCard(card("JS"));
            game.getState().setClosedByPlayer(game.getFirstPlayer());
        }

        SantaseBotMoves moves = new SantaseBotMoves(null, null, memory);
        assertThat(moves.viewOf(one, one.getSecondPlayer())).isEqualTo(moves.viewOf(two, two.getSecondPlayer()));
    }

    @Test
    @DisplayName("what it is shown it counts: a card played is gone, the trump taken for the nine is in their hand")
    void countsWhatItIsShown() {
        SantaseBotMemory memory = new SantaseBotMemory();
        SantaseGame game = table(List.of("9S", "JC", "QD", "KD", "TH", "AC"),
                List.of("AH", "KH", "QH", "9C", "TC", "AD"),
                List.of("9H", "JH", "TS", "KS", "AS", "QS", "9D", "JD", "TD", "QC", "KC", "JS"));
        int deal = game.getState().getDealNumber();
        memory.onCardShown(new SantaseCardShown(GAME, deal, null, card("TS")));
        memory.onCardShown(new SantaseCardShown(GAME, deal, "petko91", card("AD")));

        SantaseBotView view = new SantaseBotMoves(null, null, memory).viewOf(game, game.getSecondPlayer());

        assertThat(view.unseen() & bit("TS")).as("played").isZero();
        assertThat(view.opponentKnown() & bit("AD")).as("shown and kept").isNotZero();
    }

    /* ------------------------------------------------------------------ */

    /** A deal under way: the person leads, the computer is the second seat. */
    private static SantaseGame table(List<String> computer, List<String> person, List<String> deck) {
        SantaseSeat petko = seat("petko91", person);
        SantaseSeat bot = seat("Бай Спас", computer);
        bot.setBot(true);
        List<Card> cards = new ArrayList<>(deck.stream().map(SantaseBotFairnessTest::card).toList());
        SantaseGameState state = SantaseGameState.builder()
                .deck(cards)
                .trumpCard(cards.isEmpty() ? card("JS") : cards.getLast())
                .firstTurnPlayer(bot)
                .inTurnPlayer(bot)
                .dealNumber(2)
                .build();
        SantaseGame game = SantaseGame.builder().firstPlayer(petko).secondPlayer(bot).state(state).build();
        setId(game, GAME);
        return game;
    }

    private static SantaseSeat seat(String name, List<String> hand) {
        SantaseSeat seat = SantaseSeat.builder().username(name).score(20).isBlanked(false)
                .hand(new ArrayList<>(hand.stream().map(SantaseBotFairnessTest::card).toList())).build();
        setId(seat, UUID.randomUUID());
        return seat;
    }

    /** Rank then suit, as the brain's tests write them: 9 J Q K T A, then H D C S. */
    private static Card card(String c) {
        Rank rank = Rank.values()["9JQKTA".indexOf(c.charAt(0))];
        Suit suit = Suit.values()["HDCS".indexOf(c.charAt(1))];
        return Card.builder().id(UUID.nameUUIDFromBytes(c.getBytes())).suit(suit).rank(rank)
                .isPlayable(true).isLastDrawn(false).build();
    }

    private static int bit(String c) {
        return SantaseBotCards.bit(SantaseBotCards.code(card(c)));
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
