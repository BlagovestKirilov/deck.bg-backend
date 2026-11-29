package bg.deck.common.model.response;

import java.util.List;

/**
 * The games a friend has a rank in, read when the friend is opened: their best
 * rank first, then the game they have won most, then by the game's code. Empty
 * when they have no rank yet in any game: the screen says so.
 */
public record FriendRanksResponse(
        String username,
        List<GameRankView> games
) {
}
