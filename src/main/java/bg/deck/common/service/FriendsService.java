package bg.deck.common.service;

import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.enums.FriendEventType;
import bg.deck.common.enums.Rank;
import bg.deck.common.exception.NotFoundException;
import bg.deck.common.model.dto.FriendLinks;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.common.model.response.FriendEvent;
import bg.deck.common.model.response.FriendRanksResponse;
import bg.deck.common.model.response.FriendView;
import bg.deck.common.model.response.FriendsResponse;
import bg.deck.common.model.response.GameRankView;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * A player's friends page, put together: who their friends are, who is here
 * and who is playing, each friend's rank at every game, and the requests and
 * challenge waiting either way.
 */
@RequiredArgsConstructor
@Service
public class FriendsService {

    private final FriendshipService friendshipService;
    private final ChallengeService challengeService;
    private final PresenceService presenceService;
    private final List<GameRecordProvider> records;
    private final WebSocketService webSocketService;
    private final TableInviteService tableInviteService;

    /**
     * The page after this player changed something, and word to every other
     * screen they have open, so a second tab is not left showing what was.
     * The one that made the change reads its answer and, once more, the word.
     */
    public FriendsResponse changedBy(String me) {
        webSocketService.notifyFriends(me, FriendEvent.of(FriendEventType.SYNC, me));
        return pageOf(me);
    }

    public FriendsResponse pageOf(String me) {
        FriendLinks links = friendshipService.linksOf(me);
        List<FriendView> friends = links.friends().stream()
                .map(this::viewOf)
                // Who can be challenged now first: here and free, then
                // playing, then away — each by name.
                .sorted(Comparator.comparingInt(FriendsService::availability)
                        .thenComparing(FriendView::username, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return new FriendsResponse(friends, links.incoming(), links.outgoing(),
                challengeService.incomingFor(me).orElse(null),
                challengeService.outgoingFor(me).orElse(null),
                tableInviteService.tableOf(me).orElse(null));
    }

    /**
     * The games a friend has a rank in, asked for when they are opened — one
     * request, and only then. A game still in placement is left out. Their
     * best rank first; between equal ranks, the game they have won most;
     * between those, the game's code, which puts belot, santase and tabla in
     * that order and any game to come by its name, without a list of games here.
     */
    public FriendRanksResponse ranksOf(String me, String username) {
        if (!friendshipService.areFriends(me, username)) {
            throw new NotFoundException(ExceptionConstants.FRIEND_NOT_A_FRIEND);
        }
        List<GameRankView> games = records.stream()
                .map(game -> {
                    GameStatsDTO record = game.recordOf(username);
                    return new GameRankView(game.code(), record.rank(), record.wins());
                })
                .filter(game -> rankOrder(game.rank()) > Rank.UNRANKED.ordinal())
                .sorted(Comparator.comparingInt((GameRankView game) -> rankOrder(game.rank())).reversed()
                        .thenComparing(Comparator.comparingInt(GameRankView::wins).reversed())
                        .thenComparing(GameRankView::game))
                .toList();
        return new FriendRanksResponse(username, games);
    }

    /** How high a rank stands; one the server does not know sorts with the unranked. */
    private static int rankOrder(String rank) {
        try {
            return Rank.valueOf(rank).ordinal();
        } catch (IllegalArgumentException | NullPointerException e) {
            return Rank.UNRANKED.ordinal();
        }
    }

    private FriendView viewOf(String username) {
        return new FriendView(username, presenceService.isOnline(username),
                presenceService.playing(username).orElse(null));
    }

    private static int availability(FriendView friend) {
        if (friend.online() && friend.playing() == null) {
            return 0;
        }
        return friend.playing() != null ? 1 : 2;
    }
}
