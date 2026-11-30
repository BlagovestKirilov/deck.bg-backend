package bg.deck.santase.bot;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The computer's сантасе, rule by rule: each test a position and what it must
 * do there. Cards are written rank then suit - 9 J Q K T A, then H D C S -
 * and spades are trumps unless a test says otherwise.
 */
@DisplayName("The computer's сантасе")
class SantaseBotBrainTest {

    private static final int SPADES = 3;
    private final Random random = new Random(7);

    @Test
    @DisplayName("says 66 the moment it leads with 66")
    void declaresAt66() {
        SantaseBotView view = open("9H JC QD 9D JD AC", "TH KH", 66, 30).build();
        assertThat(SantaseBotBrain.decide(view, random).kind()).isEqualTo(SantaseBotActionKind.DECLARE);
    }

    @Test
    @DisplayName("never says 66 short of it")
    void neverDeclaresShort() {
        SantaseBotView view = open("9H JC QD 9D JD AC", "TH KH", 65, 30).build();
        assertThat(SantaseBotBrain.decide(view, random).kind()).isNotEqualTo(SantaseBotActionKind.DECLARE);
    }

    @Test
    @DisplayName("announces a 20 at the first lead it may, then says 66 when the 20 brings it there")
    void announcesThenDeclares() {
        SantaseBotView before = open("QH KH 9C JC 9D JD", "TH AH", 50, 30).build();
        SantaseBotDecision announce = SantaseBotBrain.decide(before, random);
        assertThat(announce.kind()).isEqualTo(SantaseBotActionKind.ANNOUNCE);
        assertThat(announce.card()).isEqualTo(card("QH"));

        SantaseBotView after = open("QH KH 9C JC 9D JD", "TH AH", 70, 30).playable("QH KH").announced().build();
        assertThat(SantaseBotBrain.decide(after, random).kind()).isEqualTo(SantaseBotActionKind.DECLARE);
    }

    @Test
    @DisplayName("announces the 40 before a 20")
    void fortyFirst() {
        // Two cards left: too few to close, so only the order of the two is in question.
        SantaseBotView view = open("QH KH QS KS 9D JD", "TH AH", 10, 10).deck(2).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.announce(card("QS")));
    }

    @Test
    @DisplayName("always exchanges the nine of trumps when it may")
    void exchangesTheNine() {
        SantaseBotView view = open("9S JC QD 9D JD AC", "TH KH", 10, 10).faceUp("AS").build();
        assertThat(SantaseBotBrain.decide(view, random).kind()).isEqualTo(SantaseBotActionKind.EXCHANGE);
    }

    @Test
    @DisplayName("takes an offer - a ten led - with a small trump")
    void trumpsAnOffer() {
        SantaseBotView view = open("JS 9D JC QD AC TC", "KH 9H JH", 20, 20).answering("TH").build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("JS")));
    }

    @Test
    @DisplayName("does not trump a small card while the deck is open")
    void doesNotTrumpSmallCards() {
        SantaseBotView view = open("JS 9D JC QD AC TC", "KH 9H TH", 20, 20).answering("JH").build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("9D")));
    }

    @Test
    @DisplayName("takes a small card with a ten of its suit, which wins surely")
    void takesWithTheTen() {
        SantaseBotView view = open("TH 9D JC QD AC TC", "KH 9H AH", 20, 20).answering("JH").build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("TH")));
    }

    @Test
    @DisplayName("never breaks a 20 it holds with the deck open, even giving up an ace")
    void neverBreaksAMarriage() {
        SantaseBotView view = open("KD QD AC TC AD TD", "KH 9H TH", 20, 20).answering("AH").build();
        int played = SantaseBotBrain.decide(view, random).card();
        assertThat(played).isNotIn(card("KD"), card("QD"));
    }

    @Test
    @DisplayName("leads a small plain card, not a ten whose ace it has not seen")
    void leadsCheaply() {
        SantaseBotView view = open("TH JD AC JS QS AD", "AH KH QC KS", 0, 20).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("JD")));
    }

    @Test
    @DisplayName("keeps a king whose queen may still come, playing something else")
    void waitsForThePartner() {
        SantaseBotView view = open("KH TC TD AS QS JS", "QH AC AD", 20, 20).deck(4).build();
        int played = SantaseBotBrain.decide(view, random).card();
        assertThat(played).isNotEqualTo(card("KH"));
    }

    @Test
    @DisplayName("does not lead trumps to draw the opponent's while the deck is open")
    void doesNotLeadTrumps() {
        SantaseBotView view = open("JS AS TS 9D JC QH", "KH AH TC", 20, 20).build();
        int played = SantaseBotBrain.decide(view, random).card();
        assertThat(played / 6).isNotEqualTo(SPADES);
    }

    @Test
    @DisplayName("keeps the ace of trumps on the first trick, though everything else in its hand costs something")
    void keepsTheTrumpAce() {
        SantaseBotView view = open("AS TC TD KH QC AH", "QH KC AC AD KS JS 9H JH", 0, 0).deck(12).build();
        assertThat(SantaseBotBrain.decide(view, random).card()).isNotEqualTo(card("AS"));
    }

    @Test
    @DisplayName("leads the ace of trumps when its eleven bring it to 66")
    void leadsTheTrumpAceFor66() {
        SantaseBotView view = open("AS TC TD KH QC AH", "QH KC AC AD KS JS 9H JH", 55, 30).deck(2).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("AS")));
    }

    @Test
    @DisplayName("its close lost, does not hand the opponent an ace to reach 66 sooner: it keeps the points")
    void doesNotFeedTheOpponentAfterAFailedClose() {
        // It closed at 30 to 50 and cannot reach 66 now; nothing of spades or trumps to answer with.
        SantaseBotView view = view("AC KD QD", "TS 9H JD TC 9C KH", 30, 50)
                .closed(true).opponentHand(2).answering("JS").build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("QD")));
    }

    @Test
    @DisplayName("in the last cards, a deal lost either way: keeps its ten of trumps from the ace it knows of")
    void keepsTheTrumpTenFromAKnownAce() {
        SantaseBotView view = view("TS TC", "QS AS", 53, 28).deck(0).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("TC")));
    }

    @Test
    @DisplayName("does not lead a small trump with the deck open while it has a plain card to lead")
    void keepsSmallTrumps() {
        SantaseBotView view = open("TC AD QC JS TH KD", "KC QD AS TS 9H JH", 10, 10).build();
        int played = SantaseBotBrain.decide(view, random).card();
        assertThat(played / 6).as("not a spade").isNotEqualTo(SPADES);
    }

    @Test
    @DisplayName("in the last cards, sure of both, leads the ace of trumps before the ten")
    void leadsFromTheTop() {
        SantaseBotView view = view("AS TS", "9H JH", 30, 20).deck(0).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("AS")));
    }

    @Test
    @DisplayName("in the last cards, goes for the ten it knows the opponent holds")
    void huntsTheTen() {
        SantaseBotView view = view("AH 9C", "TH JC", 50, 40).deck(0).build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("AH")));
    }

    @Test
    @DisplayName("closes the deck when closing wins whatever the opponent holds")
    void closesWhenSure() {
        SantaseBotView view = open("AS TS KS QS AH TH", "9H JH QH KH 9C JC QC KC JD QD KD 9D", 10, 20)
                .deck(6).faceUp("JS").opponentHand(6).build();
        assertThat(SantaseBotBrain.decide(view, random).kind()).isEqualTo(SantaseBotActionKind.CLOSE);
    }

    @Test
    @DisplayName("does not close with a hand that may not reach 66")
    void doesNotCloseWeak() {
        SantaseBotView view = open("9H JC QD 9D JD 9C", "AH TH AC TC AD TD KS QS AS TS JS KH", 10, 20)
                .deck(6).faceUp("9S").opponentHand(6).build();
        assertThat(SantaseBotBrain.decide(view, random).kind()).isNotEqualTo(SantaseBotActionKind.CLOSE);
    }

    @Test
    @DisplayName("decides a closed deck's play quickly, over the hands the opponent may hold")
    void closedDeckIsQuick() {
        SantaseBotView view = view("AH TH KD QC 9S JS", "AD TD KH QH 9H JH AC TC JC 9C", 30, 30)
                .closed(false).opponentHand(6).build();
        long start = System.nanoTime();
        SantaseBotDecision decision = SantaseBotBrain.decide(view, random);
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertThat(decision.kind()).isEqualTo(SantaseBotActionKind.PLAY);
        assertThat(view.hand() & (1 << decision.card())).as("a card it holds").isNotZero();
        assertThat(ms).as("milliseconds").isLessThan(3_000);
    }

    @Test
    @DisplayName("once the deck is closed, answers by the rules: the suit led, and higher if it can")
    void followsSuitWhenClosed() {
        SantaseBotView view = view("AH TH KD QC 9S JS", "AD TD KH QH 9H JH AC TC JC 9C", 30, 30)
                .closed(false).opponentHand(5).answering("KC").build();
        assertThat(SantaseBotBrain.decide(view, random)).isEqualTo(SantaseBotDecision.play(card("QC")));
    }

    /* ------------------------------------------------------------------ */

    /** A deal with the deck open: eight cards left, it leads, both have taken a trick. */
    private static Builder open(String hand, String unseen, int myScore, int opponentScore) {
        return view(hand, unseen, myScore, opponentScore).deck(8).faceUp("9S");
    }

    private static Builder view(String hand, String unseen, int myScore, int opponentScore) {
        Builder b = new Builder();
        b.hand = cards(hand);
        b.playable = b.hand;
        b.unseen = cards(unseen);
        b.opponentHandSize = Math.min(6, Integer.bitCount(b.unseen));
        b.myScore = myScore;
        b.opponentScore = opponentScore;
        return b;
    }

    private static int cards(String list) {
        int set = 0;
        for (String c : list.trim().split("\\s+")) {
            set |= 1 << card(c);
        }
        return set;
    }

    private static int card(String c) {
        int rank = "9JQKTA".indexOf(c.charAt(0));
        int suit = "HDCS".indexOf(c.charAt(1));
        return SantaseBotCards.code(suit, rank);
    }

    private static final class Builder {
        int hand;
        int playable;
        int unseen;
        int opponentHandSize;
        int faceUp = SantaseBotCards.NONE;
        int deck;
        boolean closed;
        boolean closedByMe;
        int led = SantaseBotCards.NONE;
        int myScore;
        int opponentScore;
        boolean announced;

        Builder deck(int size) {
            deck = size;
            if (size == 0) {
                faceUp = SantaseBotCards.NONE;
            }
            return this;
        }

        Builder faceUp(String c) {
            faceUp = card(c);
            return this;
        }

        Builder playable(String list) {
            playable = cards(list);
            return this;
        }

        Builder announced() {
            announced = true;
            return this;
        }

        Builder answering(String c) {
            led = card(c);
            return this;
        }

        Builder opponentHand(int size) {
            opponentHandSize = size;
            return this;
        }

        Builder closed(boolean byMe) {
            closed = true;
            closedByMe = byMe;
            deck = 0;
            faceUp = SantaseBotCards.NONE;
            return this;
        }

        SantaseBotView build() {
            return new SantaseBotView(hand, playable, unseen, opponentHandSize, SPADES, faceUp, deck, closed,
                    closedByMe, led == SantaseBotCards.NONE, led, myScore, opponentScore, true, true, announced, 0);
        }
    }
}
