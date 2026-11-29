package bg.deck.common.enums;

/**
 * What happened among a player's friends, as their friends topic says it. The
 * screen reads the list again on any of them; the type says what to show.
 */
public enum FriendEventType {
    /** Somebody asked to be this player's friend. */
    REQUEST,
    /** A request this player made was accepted. */
    ACCEPTED,
    /** A friendship or a request was ended, by either side. */
    REMOVED,
    /** A friend challenges this player to a game. */
    CHALLENGE,
    /** The friend this player challenged said no. */
    CHALLENGE_DECLINED,
    /** The friend who challenged this player took it back. */
    CHALLENGE_CANCELLED,
    /** Nobody answered the challenge in time. */
    CHALLENGE_EXPIRED,
    /** The challenge was accepted and the game is on. */
    GAME_STARTED,
    /**
     * A friend came, went, or moved between the lobby and a table: the list's
     * "here" and "playing" are to be read again. Said instead of every screen
     * asking on a timer.
     */
    PRESENCE,
    /**
     * This player changed something themself, from one of their screens: the
     * others they have open read the list again. Says nothing to show.
     */
    SYNC,
    /** A friend invites this player to a seat at a table of four. */
    TABLE_INVITE,
    /** Someone at this player's table answered, or a seat changed hands. */
    TABLE_UPDATED,
    /** Someone turned down a seat at the table this player is gathering. */
    TABLE_DECLINED,
    /** The table was given up before it started, or this player's seat was given to another. */
    TABLE_CANCELLED,
    /** Three minutes went by with a seat still empty. */
    TABLE_EXPIRED
}
