package bg.deck.common.service;

import bg.deck.common.enums.FriendEventType;
import bg.deck.common.exception.NotFoundException;
import bg.deck.common.model.dto.FriendLinks;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.model.response.FriendEvent;
import bg.deck.common.model.response.FriendRanksResponse;
import bg.deck.common.model.response.FriendView;
import bg.deck.common.model.response.GameRankView;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** A change made from one screen reaches the player's other screens. */
class FriendsServiceTest {

    private final FriendshipService friendships = mock(FriendshipService.class);
    private final WebSocketService sockets = mock(WebSocketService.class);
    private final FriendsService friends = new FriendsService(friendships, mock(ChallengeService.class),
            mock(PresenceService.class), List.of(record("BELOT", 12, "SILVER"), record("SANTASE", 3, "GOLD"),
                    record("TABLA", 20, "SILVER"), record("CHESS", 0, "UNRANKED")),
            sockets, mock(TableInviteService.class));

    private static GameRecordProvider record(String code, int wins, String rank) {
        return new GameRecordProvider() {
            public String code() { return code; }
            public GameStatsDTO recordOf(String username) { return new GameStatsDTO(wins, 1, rank, 0); }
        };
    }

    @Test
    void aFriendsRanksAreBestRankThenMostWinsThenByGame() {
        when(friendships.areFriends("ivan", "gosho")).thenReturn(true);

        FriendRanksResponse ranks = friends.ranksOf("ivan", "gosho");

        // Gold first; of the two silvers, tabla's 20 wins before belot's 12;
        // the game still in placement not at all.
        assertThat(ranks.games()).extracting(GameRankView::game)
                .containsExactly("SANTASE", "TABLA", "BELOT");
    }

    @Test
    void aFriendRankedNowhereHasNoGames() {
        FriendsService unranked = new FriendsService(friendships, mock(ChallengeService.class),
                mock(PresenceService.class), List.of(record("BELOT", 4, "UNRANKED")),
                sockets, mock(TableInviteService.class));
        when(friendships.areFriends("ivan", "gosho")).thenReturn(true);

        assertThat(unranked.ranksOf("ivan", "gosho").games()).isEmpty();
    }

    @Test
    void onlyAFriendsRanksAreRead() {
        assertThrows(NotFoundException.class, () -> friends.ranksOf("ivan", "stranger"));
    }

    @Test
    void theListReadsNoRecord() {
        when(friendships.linksOf("ivan")).thenReturn(new FriendLinks(List.of("gosho"), List.of(), List.of()));

        assertThat(friends.pageOf("ivan").friends()).extracting(FriendView::username).containsExactly("gosho");
    }

    @Test
    void aChangeTellsThePlayersOwnOtherScreens() {
        when(friendships.linksOf("ivan")).thenReturn(new FriendLinks(List.of(), List.of(), List.of()));

        assertThat(friends.changedBy("ivan")).isNotNull();

        verify(sockets).notifyFriends(eq("ivan"),
                argThat((FriendEvent event) -> event.type() == FriendEventType.SYNC));
    }

    @Test
    void readingThePageTellsNobody() {
        when(friendships.linksOf("ivan")).thenReturn(new FriendLinks(List.of(), List.of(), List.of()));

        friends.pageOf("ivan");

        verify(sockets, never()).notifyFriends(any(), any());
    }
}
