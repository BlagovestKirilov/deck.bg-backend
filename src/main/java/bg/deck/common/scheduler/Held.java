package bg.deck.common.scheduler;

import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;

/**
 * A game {@link StartGate} is holding: who it waits for, what starts it, and
 * what ends it if someone never comes.
 */
record Held(Set<String> waitingFor, Runnable start, Consumer<Set<String>> noShow, ScheduledFuture<?> giveUp) {
}
