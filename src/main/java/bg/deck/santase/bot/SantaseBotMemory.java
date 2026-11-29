package bg.deck.santase.bot;

import bg.deck.santase.model.event.SantaseDeckClosed;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the computer remembers that the game itself does not keep: the cards
 * put aside when a deck was closed.
 *
 * <p>A player who has followed the deal knows the cards it has not seen are
 * then these and the opponent's hand. Held here per game, for the deal in
 * play; lost on a restart, after which the computer counts every card it has
 * not seen as unseen - knowing less, never more.
 */
@Component
public class SantaseBotMemory {

    private final Map<UUID, Integer> putAside = new ConcurrentHashMap<>();

    @EventListener
    public void onDeckClosed(SantaseDeckClosed event) {
        putAside.put(event.gameId(), SantaseBotCards.maskOf(event.removed()));
    }

    /** The cards put aside when this game's deck was last closed, if remembered. */
    OptionalInt putAside(UUID gameId) {
        Integer cards = putAside.get(gameId);
        return cards == null ? OptionalInt.empty() : OptionalInt.of(cards);
    }

    void forget(UUID gameId) {
        putAside.remove(gameId);
    }
}
