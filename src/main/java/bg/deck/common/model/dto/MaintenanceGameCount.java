package bg.deck.common.model.dto;

/** One game's live numbers while a deploy waits: games being played, players searching. */
public record MaintenanceGameCount(String code, long playing, long searching) {
}
