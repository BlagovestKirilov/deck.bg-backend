package bg.deck.tabla.bot;

import lombok.experimental.UtilityClass;

/**
 * The computer's name and its pace. Kept with the bot rather than in
 * {@code Constants}: nothing outside {@code bg.deck.tabla.bot} uses them.
 */
@UtilityClass
public class TablaBotConstants {

    /**
     * The name the board shows the computer by. Usernames are Latin letters
     * and digits only, so no account can ever have it.
     */
    public static final String NAME = "Компютър";

    /** How long it "looks at the board" before its first action of a turn, in milliseconds. */
    public static final int THINK_MIN_MS = 1_000;
    public static final int THINK_MAX_MS = 1_900;

    /** Between one action and the next within a turn - each checker moved on its own. */
    public static final int STEP_MIN_MS = 650;
    public static final int STEP_MAX_MS = 1_250;

    /**
     * How often an average player does not find the best move. The other
     * times it plays its best; these times, a move close to it.
     */
    public static final double SECOND_BEST_CHANCE = 0.25;

    /** How far below the best a move may score and still be chosen as "close to it". */
    public static final double CLOSE_ENOUGH = 6.0;

    /**
     * How long a player must have searched before a game against the computer
     * counts for the rank. The screen asks at 15 seconds; a second or two is
     * allowed for the time the request takes.
     */
    public static final int RANKED_AFTER_SECONDS = 13;

    /** Said to a player asking for a ranked game against the computer without having waited. */
    public static final String RANKED_TOO_SOON =
            "Игра за ранг срещу компютъра се предлага, когато няма свободен противник.";
}
