package bg.deck.common.dashboard;

import java.time.Instant;

/**
 * One game's numbers for the dashboard: who is waiting for an opponent, what
 * is being played now, and what was played since a moment.
 *
 * <p>Implemented by each game in its own {@code dashboard} package, as
 * {@link bg.deck.common.service.PlayingProvider} is in its service package, so {@link DeckMetrics} can publish them without {@code common} knowing
 * which games there are. Each count goes through the service that owns the
 * table it reads.
 */
public interface GameActivityProvider {

    /** The game's code as the catalogue spells it. */
    String code();

    /** Players waiting for an opponent, or for a table to fill, now. */
    long searching();

    /** Games being played now. */
    long inProgress();

    /** Games started since then, friendly or ranked. A game without friendly games has none. */
    long startedSince(Instant since, boolean friendly);

    /** Games finished since then. */
    long finishedSince(Instant since);
}
