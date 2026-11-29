package bg.deck.common.model.event;

import bg.deck.common.enums.FriendEventType;

/**
 * A challenge moved on: sent ({@code CHALLENGE}), accepted
 * ({@code GAME_STARTED}), declined, cancelled or expired.
 *
 * <p>Published by {@code ChallengeService}, which keeps challenges in memory
 * only, so whoever counts them hears of each as it happens.
 *
 * @param type what happened, as the friends topic names it
 */
public record ChallengeEvent(FriendEventType type) {
}
