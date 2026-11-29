package bg.deck.common.model.dto;

/**
 * Who sits where at a table of four friends: the one who gathered it, their
 * partner across the table, and the two opponents on their left and right.
 */
public record TableLineup(
        String host,
        String partner,
        String left,
        String right
) {
}
