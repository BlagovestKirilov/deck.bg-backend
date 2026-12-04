package bg.deck.tabla.bot;

import lombok.experimental.UtilityClass;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The computer's name and its pace. Kept with the bot rather than in
 * {@code Constants}: nothing outside {@code bg.deck.tabla.bot} uses them.
 */
@UtilityClass
public class TablaBotConstants {

    /**
     * The names the computer sits down under, one drawn at random for each
     * game, so a regular sees a different opponent now and then. Cyrillic:
     * usernames are Latin letters and digits only, so no account can ever
     * have one. The table marks the seat as the computer's whatever its name.
     */
    public static final List<String> NAMES = List.of(
            "Бай Пешо", "Кака Ели");

    /** One of {@link #NAMES}, at random. */
    public static String anyName() {
        return NAMES.get(ThreadLocalRandom.current().nextInt(NAMES.size()));
    }

    /**
     * Threads playing the computer's seats, for every game of this kind at
     * once. Its steps are short - milliseconds - and mostly wait between, so
     * two carry hundreds of games; the second keeps one long think from
     * holding up the rest.
     */
    public static final int THREADS = 2;

    /** How long it "looks at the board" before its first action of a turn, in milliseconds. */
    public static final int THINK_MIN_MS = 1_000;
    public static final int THINK_MAX_MS = 1_900;

    /** Between one action and the next within a turn - each checker moved on its own. */
    public static final int STEP_MIN_MS = 650;
    public static final int STEP_MAX_MS = 1_250;

    /**
     * Its first turn after winning the opening throw: how long, from the
     * throw that decided it, before it moves. The player's screen holds the
     * decided throw for about 2.55 s and then lights the board; it moves once
     * the board is there to watch.
     */
    public static final int OPENING_WON_MIN_MS = 4_000;
    public static final int OPENING_WON_MAX_MS = 4_600;

    /**
     * A roll with no move: how long it leaves the dice on the table, its
     * ПОЧИВА beside them, before handing the turn over. Exactly what a
     * person's screen waits (PASS_SHOW_MS in TablaGame.tsx), so a blocked
     * roll looks the same whoever is across the board.
     */
    public static final int PASS_MIN_MS = 3_500;
    public static final int PASS_MAX_MS = 3_500;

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
