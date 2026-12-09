package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Card;
import bg.deck.belot.engine.Declaration;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.model.BelotBid;
import bg.deck.belot.model.BelotDeal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The computer's eyes and its choice of card, for whoever needs them: the
 * computer at its own seat ({@link BelotBotMoves}), and a person whose time
 * ran out, whose card the table plays as the computer would rather than the
 * first one the rules allow.
 *
 * <p>Static and given everything it reads, so the service that plays for an
 * absent player can ask it without depending on the computer's beans. It
 * sees what that seat sees and nothing more: its own hand, the bidding, the
 * tricks, and what was announced as the table heard it.
 */
public final class BelotBotStandIn {

    private BelotBotStandIn() {
    }

    /** The card the computer would play from this seat now. */
    public static Card cardFor(BelotDeal deal, Seat seat, List<Card> hand, List<Card> legal,
                               Map<Seat, List<Declaration>> said) {
        return BelotBotPlay.choose(view(deal, seat, hand, legal, said));
    }

    /** What the seat sees. {@code said} is empty while the bidding is on. */
    static BelotBotView view(BelotDeal deal, Seat seat, List<Card> hand, List<Card> legal,
                             Map<Seat, List<Declaration>> said) {
        List<BidAction> bids = deal.getBids().stream().map(BelotBid::action).toList();
        return new BelotBotView(seat, hand, legal, deal.getDealerSeat(), deal.bidding(), bids,
                deal.getContract(), deal.tricks(), heard(said));
    }

    /**
     * What the table has heard announced: who, and what kind - not which
     * cards. Only a belote names its suit, by the king or queen it is said with.
     */
    private static List<BelotBotSaid> heard(Map<Seat, List<Declaration>> said) {
        List<BelotBotSaid> heard = new ArrayList<>();
        said.forEach((who, declarations) -> declarations.forEach(declaration ->
                heard.add(new BelotBotSaid(who, declaration.kind(),
                        declaration.kind() == DeclarationKind.BELOTE ? declaration.suit() : null))));
        return heard;
    }
}
