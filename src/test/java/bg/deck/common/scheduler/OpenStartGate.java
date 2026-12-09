package bg.deck.common.scheduler;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * A start gate that never holds: every game starts the moment it is made,
 * as all of them did before there was a gate. For tests about what happens
 * after the start; {@code StartGateTest} is about the gate itself.
 */
public class OpenStartGate extends StartGate {

    public OpenStartGate() {
        super(null, null);
    }

    @Override
    public void hold(UUID gameId, Collection<String> people, Runnable start, Consumer<Set<String>> noShow) {
        start.run();
    }

    @Override
    public boolean isHeld(UUID gameId) {
        return false;
    }

    @Override
    public Set<String> absentFrom(UUID gameId) {
        return Set.of();
    }
}
