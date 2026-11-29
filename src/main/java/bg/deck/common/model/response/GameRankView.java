package bg.deck.common.model.response;

/**
 * One game a friend has a rank in: the game's code, the rank, and how many
 * games they have won in it. Losses are not shown to friends.
 */
public record GameRankView(
        String game,
        String rank,
        int wins
) {
}
