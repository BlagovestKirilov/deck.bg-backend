package bg.deck.belot.bot;

import bg.deck.belot.engine.BidAction;
import bg.deck.belot.engine.Card;
import bg.deck.belot.enums.BelotDealStatus;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.model.BelotBid;
import bg.deck.belot.model.BelotDeal;
import bg.deck.belot.model.BelotGame;
import bg.deck.belot.service.BelotDealService;
import bg.deck.belot.service.BelotPlayService;
import bg.deck.belot.service.BelotService;
import bg.deck.belot.service.BelotTableService;
import bg.deck.belot.service.BelotTurnService;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A computer's actions at one table, one at a time: cut the deck, say its
 * turn of the bidding, play a card. Each goes through the same
 * {@link BelotService} methods a player's request does, so it is checked by
 * the same rules and shown at the table the same way.
 *
 * <p>A bean of its own so each action runs in its own transaction, called
 * from {@link BelotBotPlayer}'s scheduler.
 */
@Log4j2
@RequiredArgsConstructor
@Component
public class BelotBotMoves {

    private final BelotService belotService;
    private final BelotTableService belotTableService;
    private final BelotDealService belotDealService;
    private final BelotPlayService belotPlayService;
    private final BelotTurnService belotTurnService;

    /**
     * How long, from now, before the computer whose turn it is at this table
     * acts - or nothing, when the seat to act is a person's or nobody's.
     *
     * <p>Counted from when its turn begins, which the table sets in the
     * future while the deal is being shown or the last hand counted, and
     * past the moment the last trick has been taken: it never acts on a
     * table the players are not looking at yet.
     */
    @Transactional(readOnly = true)
    public OptionalLong waitBeforeActing(UUID tableId) {
        Optional<BelotDeal> current = dealWithComputerToAct(tableId);
        if (current.isEmpty()) {
            return OptionalLong.empty();
        }
        BelotDeal deal = current.get();
        Instant from = deal.getTurnStartedAt() == null ? Instant.now() : deal.getTurnStartedAt();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        long think;
        if (deal.isAwaitingCut()) {
            think = r.nextLong(BelotBotConstants.CUT_MIN_MS, BelotBotConstants.CUT_MAX_MS + 1L);
        } else if (deal.getStatus() == BelotDealStatus.BIDDING) {
            think = r.nextLong(BelotBotConstants.BID_MIN_MS, BelotBotConstants.BID_MAX_MS + 1L);
        } else {
            // The first card of a hand waits for the last three cards to be
            // dealt and looked at: nobody has sorted their eight yet.
            think = deal.getPlays().isEmpty()
                    ? r.nextLong(BelotBotConstants.FIRST_CARD_MIN_MS, BelotBotConstants.FIRST_CARD_MAX_MS + 1L)
                    : r.nextLong(BelotBotConstants.CARD_MIN_MS, BelotBotConstants.CARD_MAX_MS + 1L);
            // Leading the next trick: the last one is still being taken.
            if (deal.currentTrick().isEmpty() && !deal.getPlays().isEmpty()) {
                think = Math.max(think, belotTurnService.trickPause().toMillis() + 400);
            }
        }
        long untilTurn = Math.max(0, Duration.between(Instant.now(), from).toMillis());
        return OptionalLong.of(untilTurn + think);
    }

    /** Does the next action of the computer whose turn it is at this table, if there is one. */
    @Transactional
    public void step(UUID tableId) {
        Optional<BelotDeal> current = dealWithComputerToAct(tableId);
        if (current.isEmpty()) {
            return;
        }
        BelotDeal deal = current.get();
        BelotGame table = deal.getGame();
        Seat seat = belotTurnService.toAct(deal).orElseThrow();

        if (deal.isAwaitingCut()) {
            // Anywhere in the middle half of the deck, as a hand that cuts.
            belotService.cutFor(table, deal, seat, ThreadLocalRandom.current().nextInt(8, 25));
            return;
        }
        BelotBotView view = viewOf(table, deal, seat);
        if (deal.getStatus() == BelotDealStatus.BIDDING) {
            belotService.bidFor(table, deal, BelotBotBidding.choose(view));
            return;
        }
        Card card = BelotBotPlay.choose(view);
        // What it holds it announces, and a belote it says: holding either
        // back never helps. Null takes the richest announcement.
        belotService.playFor(table, deal, seat, card, null, null);
    }

    /**
     * What the computer in this seat sees - and only that: its own cards, the
     * bidding, the tricks on the table and what was announced out loud. It
     * never looks at another hand.
     */
    BelotBotView viewOf(BelotGame table, BelotDeal deal, Seat seat) {
        boolean bidding = deal.getStatus() == BelotDealStatus.BIDDING;
        List<Card> hand = bidding
                ? belotDealService.visibleHand(table, deal, seat)
                : belotPlayService.handOf(table, deal, seat);
        List<Card> legal = bidding ? List.of() : belotPlayService.legalFor(table, deal, seat);
        List<BidAction> bids = deal.getBids().stream().map(BelotBid::action).toList();
        return new BelotBotView(seat, hand, legal, deal.getDealerSeat(), deal.bidding(), bids,
                deal.getContract(), deal.tricks(), bidding ? List.of() : heard(table, deal));
    }

    /**
     * What the table has heard announced, as the table hears it: who, and
     * what kind - not which cards. Only a belote names its suit, by the king
     * or queen it is said with.
     */
    private List<BelotBotSaid> heard(BelotGame table, BelotDeal deal) {
        List<BelotBotSaid> heard = new ArrayList<>();
        belotService.declarationsSaid(table, deal).forEach((who, said) -> said.forEach(declaration ->
                heard.add(new BelotBotSaid(who, declaration.kind(),
                        declaration.kind() == DeclarationKind.BELOTE ? declaration.suit() : null))));
        return heard;
    }

    /** The deal in progress at this table, when the seat now to act there is a computer's. */
    private Optional<BelotDeal> dealWithComputerToAct(UUID tableId) {
        return belotTableService.find(tableId)
                .filter(table -> table.getStatus() == BelotGameStatus.PLAYING)
                .flatMap(belotDealService::current)
                .filter(deal -> belotTurnService.toAct(deal)
                        .flatMap(seat -> deal.getGame().getSeats().stream()
                                .filter(taken -> taken.getSeat() == seat).findFirst())
                        .filter(taken -> taken.isBot())
                        .isPresent());
    }
}
