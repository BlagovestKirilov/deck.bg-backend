package bg.deck.santase.bot;

import lombok.experimental.UtilityClass;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The computer's name, its pace, and the numbers of the game it plays by.
 * Kept with the bot rather than in {@code Constants}: nothing outside
 * {@code bg.deck.santase.bot} uses them.
 */
@UtilityClass
public class SantaseBotConstants {

    /**
     * The names the computer sits down under, one drawn at random for each
     * game, so a regular sees a different opponent now and then. Cyrillic:
     * usernames are Latin letters and digits only, so no account can ever
     * have one. The table marks the seat as the computer's whatever its name.
     */
    public static final List<String> NAMES = List.of(
            "Бай Спас", "Кака Ваня");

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

    /** How long it "looks at its cards" before acting, in milliseconds. */
    public static final int THINK_MIN_MS = 1_100;
    public static final int THINK_MAX_MS = 2_000;

    /** Between one action and the next of the same turn - an announcement, then the card. */
    public static final int STEP_MIN_MS = 900;
    public static final int STEP_MAX_MS = 1_400;

    /**
     * After a trick it took, before it leads again. The player's screen holds
     * the trick on the table for 1.5 s, then the two cards are drawn (about
     * 0.75 s) and the new one turns over in the hand (0.5 s): the next card is
     * led only once the player has seen what they drew.
     */
    public static final int TRICK_MIN_MS = 3_200;
    public static final int TRICK_MAX_MS = 4_000;

    /**
     * After a deal ends, before it cuts the next one. The player's screen
     * holds the last trick (1.5 s) and shows the deal's result (2 s) before it
     * spreads the deck: cutting after that, the cut and the deal are played
     * out from the moment it cuts, and AFTER_CUT covers them. Cut sooner, the
     * screen played them late, and it led before the player had their cards.
     * Within the 8 s the server gives a cutter.
     */
    public static final int NEW_DEAL_MIN_MS = 6_000;
    public static final int NEW_DEAL_MAX_MS = 7_000;

    /** Before it cuts the first deal of a game: no result to read, only the deck spread. */
    public static final int FIRST_DEAL_MIN_MS = 2_000;
    public static final int FIRST_DEAL_MAX_MS = 3_000;

    /**
     * After it cuts and before it leads. The player's screen plays the cut
     * and the deal out in about 4.4 s - their six cards are in at 2.7 s, the
     * trump turned up and the deck laid across it at 4.4 s - and then the
     * player has at least three seconds to look at their hand.
     */
    public static final int AFTER_CUT_MIN_MS = 7_500;
    public static final int AFTER_CUT_MAX_MS = 8_300;

    /**
     * How long a player must have searched before a game against the computer
     * counts for the rank. The screen asks at 15 seconds; a second or two is
     * allowed for the time the request takes.
     */
    public static final int RANKED_AFTER_SECONDS = 13;

    /** Said to a player asking for a ranked game against the computer without having waited. */
    public static final String RANKED_TOO_SOON =
            "Игра за ранг срещу компютъра се предлага, когато няма свободен противник.";

    /** The cards left in the deck after dealing: before the first trick nothing may be announced. */
    static final int FULL_DECK = 12;
    /** What wins a deal. */
    static final int WINNING_SCORE = 66;
    static final int TWENTY = 20;
    static final int FORTY = 40;
    /** What a deck closed short of 66 gives the other side. */
    static final int FAILED_CLOSE_POINTS = 3;

    /**
     * How many of the deal's points, on average over the opponent's possible
     * hands, two moves may differ by and still count as ending the same - so
     * the card it keeps decides between them, not a point or two.
     */
    static final int MARGIN_SLACK = 2;

    /** How many of the opponent's possible hands are played out, at most, for one decision. */
    static final int SAMPLES = 40;
    /** The share of the opponent's possible hands closing must win before the deck is closed. */
    static final double CLOSE_WIN_RATE = 0.9;
    /** Its points, its cards' points and its marriages together must reach this before closing is weighed. */
    static final int CLOSE_REACH = 50;
    /** What taking a trick is worth on top when it brings the score to 66, to be said at the next lead. */
    static final int REACHES_66 = 50;
}
