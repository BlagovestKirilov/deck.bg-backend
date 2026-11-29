package bg.deck.common.model.response;

import com.fasterxml.jackson.annotation.JsonInclude;


/**
 * One friend as the list shows them: whether they are here, and the game they
 * are playing if they are. Their record at each game is not here: it is read
 * only when a friend is opened ({@link FriendRanksResponse}), so the list —
 * read on every change — asks no game for anything.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FriendView(
        String username,
        boolean online,
        /** The code of the game they are in now, or null. */
        String playing
) {
}
