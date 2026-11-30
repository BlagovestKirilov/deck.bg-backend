package bg.deck.santase.bot;

import bg.deck.santase.model.event.SantaseCardShown;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The computer's memory of a deal: every card it has seen played, and the
 * cards the opponent has shown from their hand - the trump card taken for the
 * nine, the partner of a 20 or 40. It counts from these, as a player at the
 * table does, and never looks at a hand or the deck.
 *
 * <p>Held per game, for the deal in play. Lost on a restart, after which the
 * computer counts every card it does not hold or see as unseen - knowing
 * less, never more.
 */
@Component
public class SantaseBotMemory {

    private final Map<UUID, SantaseBotDealMemory> deals = new ConcurrentHashMap<>();

    @EventListener
    public void onCardShown(SantaseCardShown event) {
        SantaseBotDealMemory deal = deals.compute(event.gameId(), (id, now) ->
                now == null || now.dealNumber != event.dealNumber() ? new SantaseBotDealMemory(event.dealNumber()) : now);
        synchronized (deal) {
            int card = SantaseBotCards.code(event.card());
            if (event.holder() == null) {
                deal.play(card);
            } else {
                deal.show(event.holder(), card);
            }
        }
    }

    /** The cards played so far in this deal, as far as it remembers. */
    int played(UUID gameId, int dealNumber) {
        SantaseBotDealMemory deal = deals.get(gameId);
        if (deal == null || deal.dealNumber != dealNumber) {
            return 0;
        }
        synchronized (deal) {
            return deal.played;
        }
    }

    /** The cards this player has shown and still holds, in this deal. */
    int shownBy(UUID gameId, int dealNumber, String holder) {
        SantaseBotDealMemory deal = deals.get(gameId);
        if (deal == null || deal.dealNumber != dealNumber) {
            return 0;
        }
        synchronized (deal) {
            return deal.shown.getOrDefault(holder, 0);
        }
    }

    void forget(UUID gameId) {
        deals.remove(gameId);
    }
}
