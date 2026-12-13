package bg.deck.common.enums;

/**
 * What an account may do. One per account: a user plays; an admin plays and
 * also runs the site from /admin. A guest is no account at all, see
 * {@link #ROLE_GUEST}.
 *
 * <p>Nothing in the application grants {@link #ROLE_ADMIN} — it is set by
 * hand in the database, so a stolen session can never make another admin.
 */
public enum Role {
    ROLE_USER,
    ROLE_ADMIN,
    /**
     * A visitor playing the computer without an account: a token, never a
     * {@code users} row. Kept off every table with people at it and off
     * everything that belongs to an account.
     */
    ROLE_GUEST
}