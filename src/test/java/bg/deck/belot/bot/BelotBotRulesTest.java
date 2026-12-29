package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Bidding;
import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.Deck;
import bg.deck.belot.engine.LegalMoves;
import bg.deck.belot.engine.Play;
import bg.deck.belot.engine.Trick;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.DeclarationKind;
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
    @DisplayName("at всичко коз, takes its jacks first; with nothing that takes, works on its long suit with a small card")
    void worksOnALongSuit() {
        BelotBotView jacks = play("JS JH 9H 9D 7D AC TC KC", Contract.ALL_TRUMPS, ME, Seat.WEST);
        assertThat(BelotBotPlay.choose(jacks).rank()).isEqualTo(Rank.JACK);
        BelotBotView none = play("9H 8H 9D 7D KC QC 8C 7S", Contract.ALL_TRUMPS, ME, Seat.WEST);
        assertThat(BelotBotPlay.choose(none)).isEqualTo(card("8C"));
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
                List.of(BidAction.bid(Seat.NORTH, Contract.NO_TRUMPS)), Contract.NO_TRUMPS, tricks, List.of());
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

    @Test
    @DisplayName("partner leads to it: it takes with its ace, and gives the suit back")
    void takesPartnersLeadAndReturnsIt() {
        BelotBotView taking = play("AH 8H 8S 7S 9D 8D 7C 8C", Contract.NO_TRUMPS, Seat.WEST, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("KH")), new Play(Seat.WEST, card("7H"))));
        assertThat(BelotBotPlay.choose(taking)).isEqualTo(card("AH"));

        BelotBotView leading = then(play("8H 8S 7S 9D 8D 7C 8C", Contract.NO_TRUMPS, Seat.WEST, Seat.EAST),
                List.of(trick(Seat.NORTH, "KH 7H AH QH")));
        assertThat(BelotBotPlay.choose(leading)).isEqualTo(card("8H"));
    }

    @Test
    @DisplayName("last on a plain suit under a trump contract: takes with the ace, not the jack")
    void takesAPlainSuitWithItsRichest() {
        BelotBotView view = play("AH TH JH 8S 9D 8D 7C 8C", Contract.SPADES, Seat.WEST, Seat.SOUTH,
                List.of(), List.of(new Play(Seat.EAST, card("QH")), new Play(Seat.NORTH, card("7H")),
                        new Play(Seat.WEST, card("8H"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("AH"));
    }

    @Test
    @DisplayName("at без коз, works on its long suit before it cashes its aces")
    void atNoTrumpsTheLongSuitComesFirst() {
        BelotBotView view = play("AS AH KC QC 8C 7C 9D 7D", Contract.NO_TRUMPS, ME, Seat.WEST);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("7C"));
    }

    @Test
    @DisplayName("takes with the jack of trumps, not the nine beside it")
    void takesWithTheTopOfARow() {
        BelotBotView view = play("JH 9H 8S 7S 9D 8D 7C 8C", Contract.HEARTS, Seat.WEST, Seat.SOUTH,
                List.of(), List.of(new Play(Seat.EAST, card("QH")), new Play(Seat.NORTH, card("7H")),
                        new Play(Seat.WEST, card("8H"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("JH"));
    }

    @Test
    @DisplayName("leading всичко коз: it takes its jack and nine before it works on a long suit")
    void takesItsOwnBeforeALongSuit() {
        BelotBotView view = play("JH 9H KS QS 8S 7D 7C 8C", Contract.ALL_TRUMPS, ME, Seat.EAST);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("JH"));
    }

    @Test
    @DisplayName("keeps its last trump for the last trick rather than drawing with it")
    void keepsATrumpForTheLastTrick() {
        BelotBotView view = then(play("JH AS KS 7D 8D", Contract.HEARTS, ME, Seat.EAST),
                List.of(trick(ME, "9H 7H 8H QH"), trick(ME, "TH KH 7C 8C"), trick(Seat.WEST, "AC 9C TC QC")));
        assertThat(BelotBotPlay.choose(view).suit()).isNotEqualTo(Suit.HEARTS);
    }

    @Test
    @DisplayName("holding the only trumps left, it leads its other cards and keeps them for the last trick")
    void keepsTheOnlyTrumps() {
        // South drew the trumps with its partner: the ten is the last there is.
        BelotBotView view = then(play("TC AS TD QS", Contract.CLUBS, ME, ME), List.of(
                trick(Seat.EAST, "AH 9H QH 8H"), trick(Seat.EAST, "TH 8C 7H KH"),
                trick(Seat.NORTH, "9C QC JC 7C"), trick(ME, "AC 8D 7D KC")));
        assertThat(BelotBotPlay.choose(view).suit()).isNotEqualTo(Suit.CLUBS);
        // Two of them, and nothing beside them that takes a trick.
        BelotBotView two = then(play("TC 8C 9D QS", Contract.CLUBS, ME, ME), List.of(
                trick(Seat.EAST, "AH 9H QH 8H"), trick(Seat.EAST, "TH KC 7H KH"),
                trick(Seat.NORTH, "9C QC JC 7C"), trick(ME, "AC 8D 7D KD")));
        assertThat(BelotBotPlay.choose(two).suit()).isNotEqualTo(Suit.CLUBS);
    }

    @Test
    @DisplayName("in the last tricks, cards in a row go from the top: the ace before the ten")
    void lastTricksFromTheTop() {
        List<Trick> tricks = sixTricksWithout("AH TH", "9S 8S 7S 7H 8H 9H");
        List<Card> hand = cards("AH TH");
        BelotBotView view = new BelotBotView(ME, hand, hand,
                Seat.EAST, biddingOf(Seat.EAST, List.of(BidAction.bid(Seat.NORTH, Contract.NO_TRUMPS))),
                List.of(BidAction.bid(Seat.NORTH, Contract.NO_TRUMPS)), Contract.NO_TRUMPS, tricks, List.of());
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("AH"));
    }

    @Test
    @DisplayName("in the last tricks, it draws the jack of trumps before the nine")
    void lastTricksJackBeforeNine() {
        List<Trick> tricks = sixTricksWithout("JH 9H", "9S 8S 7S 7H 8H AH");
        List<Card> hand = cards("JH 9H");
        BelotBotView view = new BelotBotView(ME, hand, hand,
                Seat.EAST, biddingOf(Seat.EAST, List.of(BidAction.bid(Seat.NORTH, Contract.HEARTS))),
                List.of(BidAction.bid(Seat.NORTH, Contract.HEARTS)), Contract.HEARTS, tricks, List.of());
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("JH"));
    }

    /* ------------------------------------------------------------------
       What it reads from what was announced
       ------------------------------------------------------------------ */

    @Test
    @DisplayName("a belote said with the king: the queen is in that hand")
    void beloteLeavesTheOtherCard() {
        BelotBotView view = then(play("JS 9S 8S AC 7C KD 7D", Contract.ALL_TRUMPS, Seat.WEST, Seat.SOUTH),
                List.of(trick(Seat.WEST, "KH 7H 8H TH")), new BelotBotSaid(Seat.WEST, DeclarationKind.BELOTE, Suit.HEARTS));
        assertThat(BelotBotReading.held(view).get(Seat.WEST)).containsExactly(card("QH"));
        assertThat(BelotBotReading.held(view).get(Seat.NORTH)).isEmpty();
    }

    @Test
    @DisplayName("a hundred announced: it places the cards that are in every sequence still possible")
    void sequenceWhereItCanOnlyBe() {
        // Its nines and tens break every five in a row but two, both of hearts.
        BelotBotView view = then(play("9C TC 9D TD 9S TS 7H AH", Contract.ALL_TRUMPS, Seat.EAST, Seat.SOUTH),
                List.of(), new BelotBotSaid(Seat.EAST, DeclarationKind.QUINTE, null));
        assertThat(BelotBotReading.held(view).get(Seat.EAST))
                .containsExactlyInAnyOrderElementsOf(cards("9H TH JH QH"));
    }

    @Test
    @DisplayName("a terz that may be in many places tells it nothing sure")
    void sequenceThatCouldBeAnywhere() {
        BelotBotView view = then(play("JH 9H 8H AC 7C KD 7D 8S", Contract.ALL_TRUMPS, Seat.EAST, Seat.SOUTH),
                List.of(), new BelotBotSaid(Seat.EAST, DeclarationKind.TERZ, null));
        assertThat(BelotBotReading.held(view).get(Seat.EAST)).isEmpty();
    }

    @Test
    @DisplayName("a carré announced when it holds one of every rank but the queens: four queens there")
    void carreOfTheOnlyRankLeft() {
        BelotBotView view = then(play("JC 9C AC TC KC 7D 8D 7S", Contract.ALL_TRUMPS, Seat.WEST, Seat.SOUTH),
                List.of(), new BelotBotSaid(Seat.WEST, DeclarationKind.CARRE, null));
        assertThat(BelotBotReading.held(view).get(Seat.WEST))
                .containsExactlyInAnyOrderElementsOf(cards("QC QD QH QS"));
    }

    @Test
    @DisplayName("a card it knows its partner to hold is no danger to its own")
    void partnersCardIsNoDanger() {
        BelotBotView plain = play("9H AC TC KC QC 7D 8D 7S", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST);
        assertThat(BelotBotPlay.isMaster(plain, card("9H"))).isFalse();
        // Partner's carré can only be of jacks: the jack of hearts is with it.
        BelotBotView told = then(plain, List.of(), new BelotBotSaid(Seat.NORTH, DeclarationKind.CARRE, null));
        assertThat(BelotBotPlay.isMaster(told, card("9H"))).isTrue();
    }

    @Test
    @DisplayName("a hand fits what its seat announced only with the cards of it, played or held")
    void handFitsWhatWasAnnounced() {
        BelotBotView view = then(play("JS 9S 8S AC 7C KD 7D", Contract.ALL_TRUMPS, Seat.WEST, Seat.SOUTH),
                List.of(trick(Seat.WEST, "9H 7D 8D TS")), new BelotBotSaid(Seat.WEST, DeclarationKind.TERZ, null));
        assertThat(BelotBotReading.fits(view, Seat.WEST, cards("7H 8H KC"))).isTrue();
        assertThat(BelotBotReading.fits(view, Seat.WEST, cards("7H QH KC"))).isFalse();
    }

    /* ------------------------------------------------------------------
       Signals between partners
       ------------------------------------------------------------------ */

    @Test
    @DisplayName("partner throws a jack on its trick: it leads that suit at once")
    void leadsTheSuitPartnerAskedFor() {
        BelotBotView before = play("9S AS 7D 8D KH QH 7C", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST);
        // Its jack of spades took; north, out of spades, threw the jack of diamonds.
        BelotBotView view = then(before, List.of(trick(ME, "JS 7S JD 8S")));
        assertThat(BelotBotReading.askedFor(view, Seat.NORTH)).contains(Suit.DIAMONDS);
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("7D"));
        // Without the jack thrown it would take its own trick first.
        assertThat(BelotBotPlay.choose(then(before, List.of(trick(ME, "JS 7S QS 8S"))))).isEqualTo(card("9S"));
    }

    @Test
    @DisplayName("the suit asked for is asked for no more once it has been led")
    void askedOnlyUntilLed() {
        BelotBotView view = then(play("9S AS 8D KH QH 7C", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST),
                List.of(trick(ME, "JS 7S JD 8S"), trick(ME, "7D QD 9D KD")));
        assertThat(BelotBotReading.askedFor(view, Seat.NORTH)).isEmpty();
    }

    @Test
    @DisplayName("partner takes the trick surely: it throws the jack of a suit it commands, to ask for it")
    void asksForItsSuit() {
        BelotBotView view = play("JH 9H AH 7D 8D 7C 8C QC", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("JS")), new Play(Seat.WEST, card("7S"))));
        assertThat(BelotBotPlay.choose(view)).isEqualTo(card("JH"));
    }

    @Test
    @DisplayName("two in a row from the top are enough to ask; a jack without its nine is not thrown")
    void asksOnlyWithCardsInARowFromTheTop() {
        BelotBotView row = play("JH 9H 7D 8D KD 7C 8C QC", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("JS")), new Play(Seat.WEST, card("7S"))));
        assertThat(BelotBotPlay.choose(row)).isEqualTo(card("JH"));
        BelotBotView gap = play("JH AH 7D 8D KD 7C 8C QC", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("JS")), new Play(Seat.WEST, card("7S"))));
        assertThat(BelotBotPlay.choose(gap)).isNotEqualTo(card("JH"));
    }

    @Test
    @DisplayName("it asks only on a trick that is surely its side's")
    void doesNotAskOnATrickNotYetWon() {
        // North's nine of spades may still be taken by the jack behind it.
        BelotBotView view = play("JH 9H 7D 8D KD 7C 8C QC", Contract.ALL_TRUMPS, Seat.NORTH, Seat.EAST,
                List.of(), List.of(new Play(Seat.NORTH, card("9S")), new Play(Seat.WEST, card("7S"))));
        assertThat(BelotBotPlay.choose(view)).isNotEqualTo(card("JH"));
    }

    @Test
    @DisplayName("what partner throws, partner has not: it does not lead to that suit")
    void doesNotLeadWhatPartnerThrewAway() {
        BelotBotView before = play("9S 8D 9D QD 7C 8C 7H", Contract.HEARTS, Seat.WEST, Seat.EAST);
        assertThat(BelotBotPlay.choose(then(before, List.of(trick(ME, "AS 7S KS 8S")))).suit())
                .isEqualTo(Suit.DIAMONDS);
        // North, out of spades, threw a small diamond on its ace.
        BelotBotView view = then(before, List.of(trick(ME, "AS 7S 7D 8S")));
        assertThat(BelotBotReading.thrownAway(view, Seat.NORTH)).containsExactly(Suit.DIAMONDS);
        assertThat(BelotBotPlay.choose(view).suit()).isEqualTo(Suit.CLUBS);
    }

    /* ------------------------------------------------------------------ */

    /** What it says with these five cards, after what was said before it. */
    private static BidAction bid(String hand, Seat dealer, BidAction... before) {
        List<BidAction> said = Arrays.asList(before);
        Bidding bidding = biddingOf(dealer, said);
        assertThat(bidding.toAct()).as("its turn to speak").isEqualTo(ME);
        return BelotBotBidding.choose(new BelotBotView(ME, cards(hand), List.of(), dealer, bidding, said, null, List.of(), List.of()));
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
                contract, tricks, List.of());
    }

    /** The same deal after these finished tricks, it to lead, with this announced at the table. */
    private static BelotBotView then(BelotBotView view, List<Trick> tricks, BelotBotSaid... said) {
        return new BelotBotView(view.seat(), view.hand(), view.hand(), view.dealer(), view.bidding(), view.bids(),
                view.contract(), tricks, List.of(said));
    }

    /** A finished trick: the cards in the order played, from this seat round the table. */
    private static Trick trick(Seat leader, String four) {
        List<Play> plays = new ArrayList<>();
        Seat seat = leader;
        for (Card card : cards(four)) {
            plays.add(new Play(seat, card));
            seat = seat.next();
        }
        return new Trick(plays);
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
