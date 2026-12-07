package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Bidding;
import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.Deck;
import bg.deck.belot.engine.LegalMoves;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The computer's belot, rule by rule: each test a position and what it must
 * do there. Cards are written rank then suit - 7 8 9 T J Q K A, then C D H S.
 * It sits south; its partner is north.
 */
@DisplayName("The computer's belot")
class BelotBotRulesTest {

    private static final Seat ME = Seat.SOUTH;

    /* ------------------------------------------------------------------
       Bidding
       ------------------------------------------------------------------ */

    @Test
    @DisplayName("opens a suit with the jack, two more trumps and an ace outside")
    void opensASuit() {
        assertThat(bid("JH 8H 7H AS 7C", Seat.WEST)).isEqualTo(BidAction.bid(ME, Contract.HEARTS));
    }

    @Test
    @DisplayName("passes three trumps to the nine")
    void passesThreeToTheNine() {
        assertThat(bid("9H 8H 7H AS 7C", Seat.WEST)).isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("opens four trumps to the nine")
    void opensFourToTheNine() {
        assertThat(bid("9H KH 8H 7H 7C", Seat.WEST)).isEqualTo(BidAction.bid(ME, Contract.HEARTS));
    }

    @Test
    @DisplayName("passes two jacks and a nine with nothing beside them")
    void passesTwoJacksAndANine() {
        assertThat(bid("JH 9H JS 7C 8D", Seat.WEST)).isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("says всичко коз on three bare jacks when its side plays first, and passes them when it does not")
    void threeBareJacks() {
        assertThat(bid("JH JS JC 7D 8D", Seat.WEST)).isEqualTo(BidAction.bid(ME, Contract.ALL_TRUMPS));
        // North deals: west speaks and plays first.
        assertThat(bid("JH JS JC 7D 8D", Seat.NORTH, BidAction.pass(Seat.WEST))).isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("says без коз with two aces and four sure tricks, and not with three")
    void noTrumps() {
        assertThat(bid("AH TH KH AS 7C", Seat.WEST)).isEqualTo(BidAction.bid(ME, Contract.NO_TRUMPS));
        assertThat(bid("AH TH AS KS 7C", Seat.WEST)).isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("never says без коз over its partner's suit")
    void noNoTrumpsOverPartner() {
        BidAction said = bid("AH TH KH AS AC", Seat.EAST,
                BidAction.bid(Seat.NORTH, Contract.HEARTS), BidAction.pass(Seat.WEST));
        assertThat(said).isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("reaches for всичко коз over an opponent's без коз: better 26 than 35")
    void allTrumpsOverTheirNoTrumps() {
        BidAction said = bid("JH JS 7C 8D 7S", Seat.NORTH, BidAction.bid(Seat.WEST, Contract.NO_TRUMPS));
        assertThat(said).isEqualTo(BidAction.bid(ME, Contract.ALL_TRUMPS));
    }

    @Test
    @DisplayName("says контра only with four tricks against their suit")
    void contra() {
        assertThat(bid("JH AS AC AD 7S", Seat.NORTH, BidAction.bid(Seat.WEST, Contract.HEARTS)))
                .isEqualTo(BidAction.contra(ME));
        assertThat(bid("JH AS AC 8D 7S", Seat.NORTH, BidAction.bid(Seat.WEST, Contract.HEARTS)))
                .isNotEqualTo(BidAction.contra(ME));
    }

    @Test
    @DisplayName("names its own suit over theirs with a jack, a second trump and an ace - but not sitting in their suit")
    void overcall() {
        assertThat(bid("JS 7S AH KH 9C", Seat.NORTH, BidAction.bid(Seat.WEST, Contract.CLUBS)))
                .isEqualTo(BidAction.bid(ME, Contract.SPADES));
        assertThat(bid("JS 7S AC KC 9C", Seat.NORTH, BidAction.bid(Seat.WEST, Contract.CLUBS)))
                .isEqualTo(BidAction.pass(ME));
    }

    @Test
    @DisplayName("with four of a kind in five cards, names the suit of the fifth")
    void fourOfAKind() {
        assertThat(bid("KH KS KC KD 7D", Seat.WEST)).isEqualTo(BidAction.bid(ME, Contract.DIAMONDS));
    }

    /* ------------------------------------------------------------------
       Play
       ------------------------------------------------------------------ */

    @Test
    @DisplayName("its side named the trump: leads the jack of trumps to draw theirs")
    void drawsTrumps() {
        BelotBotView view = play("JH 9H 8H AC 7C KD 7D 8S", Contract.HEARTS, ME, Seat.WEST);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("JH"));
    }

    @Test
    @DisplayName("the declarer's partner leads a trump at the first chance")
    void partnerOfDeclarerLeadsTrumps() {
        BelotBotView view = play("8H 7H AC TC KD 7D 8S 7S", Contract.HEARTS, Seat.NORTH, Seat.WEST);
        assertThat(BelotBotPlay.choose(view).suit()).isEqualTo(Suit.HEARTS);
    }

    @Test
    @DisplayName("at всичко коз, works on its long suit with a small card rather than cashing its jacks")
    void worksOnALongSuit() {
        BelotBotView view = play("JS JH 9H 9D 7D AC TC KC", Contract.ALL_TRUMPS, ME, Seat.WEST);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("KC"));
    }

    @Test
    @DisplayName("at без коз, a bare ace in its partner's suit is led at once, so the suit is not blocked")
    void unblocksPartnersSuit() {
        BelotBotView view = play("AS KH QH 7H TD 8D 9C 7C", Contract.NO_TRUMPS, ME, Seat.WEST,
                List.of(BidAction.bid(Seat.NORTH, Contract.SPADES), BidAction.pass(Seat.WEST),
                        BidAction.bid(ME, Contract.NO_TRUMPS)), List.of());
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("AS"));
    }

    @Test
    @DisplayName("partner named a suit: with no trick of its own, it leads that suit")
    void leadsPartnersSuit() {
        BelotBotView view = play("8S 7S KH QH 7H 9D 8D 7C", Contract.ALL_TRUMPS, Seat.NORTH, Seat.WEST,
                List.of(BidAction.bid(Seat.NORTH, Contract.SPADES), BidAction.pass(Seat.WEST),
                        BidAction.pass(ME), BidAction.pass(Seat.EAST), BidAction.bid(Seat.NORTH, Contract.ALL_TRUMPS)),
                List.of());
        assertThat(BelotBotPlay.choose(view).suit()).isEqualTo(Suit.SPADES);
    }

    @Test
    @DisplayName("partner takes the trick surely: it gives its ten, not its king")
    void givesPointsToPartner() {
        BelotBotView view = play("TH KH 8S 7S 9D 8D 7C 8C", Contract.NO_TRUMPS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("AH")), new Play(Seat.WEST, card("7H"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("TH"));
    }

    @Test
    @DisplayName("partner draws the jack of trumps: it keeps its covered nine")
    void keepsTheCoveredNine() {
        BelotBotView view = play("9H 8H AC 7C KD 7D 8S 7S", Contract.HEARTS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("JH")), new Play(Seat.WEST, card("7H"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("8H"));
    }

    @Test
    @DisplayName("last to play with an opponent taking the trick: takes it as cheaply as it can")
    void takesCheaplyWhenLast() {
        BelotBotView view = play("AH KH 8S 7S 9D 8D 7C 8C", Contract.NO_TRUMPS, Seat.WEST, Seat.SOUTH,
                List.of(), List.of(new Play(Seat.EAST, card("QH")), new Play(Seat.NORTH, card("7H")),
                        new Play(Seat.WEST, card("8H"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("KH"));
    }

    @Test
    @DisplayName("cannot take the trick: gives the least it has")
    void givesTheLeast() {
        BelotBotView view = play("9H 8H 8S 7S 9D 8D 7C 8C", Contract.NO_TRUMPS, Seat.WEST, Seat.SOUTH,
                List.of(), List.of(new Play(Seat.EAST, card("AH")), new Play(Seat.NORTH, card("7H")),
                        new Play(Seat.WEST, card("QH"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("8H"));
    }

    @Test
    @DisplayName("in the last tricks, takes the last trick's ten with the card that wins it")
    void lastTricks() {
        // Two cards each; north led the queen of hearts, west covered with the king.
        List<Trick> before = sixTricksWithout("AH QH KH 7C", "9S 8S 7S 7H");
        List<Trick> tricks = new ArrayList<>(before);
        tricks.add(new Trick(List.of(new Play(Seat.NORTH, card("QH")), new Play(Seat.WEST, card("KH")))));
        List<Card> hand = cards("AH 7C");
        BelotBotView view = new BelotBotView(ME, hand, LegalMoves.of(hand, tricks.getLast(), ME, Contract.NO_TRUMPS),
                Seat.EAST, biddingOf(Seat.EAST, List.of(BidAction.bid(Seat.NORTH, Contract.NO_TRUMPS))),
                List.of(BidAction.bid(Seat.NORTH, Contract.NO_TRUMPS)), Contract.NO_TRUMPS, tricks);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("AH"));
    }

    @Test
    @DisplayName("sees no hand but its own: everything else is what it has not seen")
    void seesOnlyItsOwnHand() {
        BelotBotView view = play("JH 9H 8H AC 7C KD 7D 8S", Contract.HEARTS, ME, Seat.WEST);
        assertThat(view.unseen()).hasSize(24).doesNotContainAnyElementsOf(view.hand());
        List<Card> all = new ArrayList<>(view.unseen());
        all.addAll(view.hand());
        assertThat(all).containsExactlyInAnyOrderElementsOf(Deck.full());
    }

    /* ------------------------------------------------------------------ */

    /** What it says with these five cards, after what was said before it. */
    private static BidAction bid(String hand, Seat dealer, BidAction... before) {
        List<BidAction> said = Arrays.asList(before);
        Bidding bidding = biddingOf(dealer, said);
        assertThat(bidding.toAct()).as("its turn to speak").isEqualTo(ME);
        return BelotBotBidding.choose(new BelotBotView(ME, cards(hand), List.of(), dealer, bidding, said, null, List.of()));
    }

    private static Bidding biddingOf(Seat dealer, List<BidAction> said) {
        Bidding bidding = Bidding.startedBy(dealer);
        for (BidAction action : said) {
            bidding = bidding.apply(action);
        }
        return bidding;
    }

    /** A deal being played: it holds these eight, this seat holds the contract, and it leads. */
    private static BelotBotView play(String hand, Contract contract, Seat declarer, Seat dealer) {
        return play(hand, contract, declarer, dealer, List.of(BidAction.bid(declarer, contract)), List.of());
    }

    private static BelotBotView play(String hand, Contract contract, Seat declarer, Seat dealer,
                                     List<BidAction> said, List<Play> onTheTable) {
        List<BidAction> bids = said.isEmpty() ? List.of(BidAction.bid(declarer, contract)) : said;
        Bidding bidding = new Bidding(dealer, dealer.next(), contract, declarer,
                bg.deck.belot.enums.Doubling.NONE, 3, true);
        List<Card> cards = cards(hand);
        Trick trick = new Trick(onTheTable);
        List<Trick> tricks = onTheTable.isEmpty() ? List.of() : List.of(trick);
        return new BelotBotView(ME, cards, LegalMoves.of(cards, trick, ME, contract), dealer, bidding, bids,
                contract, tricks);
    }

    /** Six finished tricks made of every card but these eight, four to a trick, north leading each. */
    private static List<Trick> sixTricksWithout(String mineAndOnTable, String others) {
        List<Card> rest = new ArrayList<>(Deck.full());
        rest.removeAll(cards(mineAndOnTable));
        rest.removeAll(cards(others));
        List<Trick> tricks = new ArrayList<>();
        Seat[] order = {Seat.NORTH, Seat.WEST, Seat.SOUTH, Seat.EAST};
        // Suit by suit, so nobody is shown out of a suit by these tricks.
        rest.sort(java.util.Comparator.comparing((Card card) -> card.suit()).thenComparing(Card::rank));
        for (int t = 0; t < 6; t++) {
            List<Play> plays = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                plays.add(new Play(order[i], rest.get(t * 4 + i)));
            }
            tricks.add(new Trick(plays));
        }
        return tricks;
    }

    private static List<Card> cards(String list) {
        List<Card> cards = new ArrayList<>();
        for (String each : list.trim().split("\\s+")) {
            cards.add(card(each));
        }
        return cards;
    }

    private static Card card(String c) {
        Rank rank = switch (c.charAt(0)) {
            case '7' -> Rank.SEVEN;
            case '8' -> Rank.EIGHT;
            case '9' -> Rank.NINE;
            case 'T' -> Rank.TEN;
            case 'J' -> Rank.JACK;
            case 'Q' -> Rank.QUEEN;
            case 'K' -> Rank.KING;
            default -> Rank.ACE;
        };
        Suit suit = Suit.values()["CDHS".indexOf(c.charAt(1))];
        return new Card(suit, rank);
    }
}
