package bg.deck.belot.bot;

import lombok.experimental.UtilityClass;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The computers' names, their pace, and how many threads play them. Kept with
 * the bot rather than in {@code Constants}: nothing else uses them.
 */
@UtilityClass
public class BelotBotConstants {

    /**
     * The names the computers sit down under, three different ones at a
     * table. Cyrillic: usernames are Latin letters and digits only, so no
     * account can ever have one. Eight letters at most: a side seat on a
     * phone has room for no more beside the mark. The table marks the seat
     * as the computer's whatever its name.
     */
    public static final List<String> NAMES = List.of(
            "Бай Дечо", "Бай Нако", "Кака Ани", "Кака Ния", "Бате Ицо", "Бате Ачо");

    /** {@link #NAMES} in an order of chance: a table takes the first it needs. */
    public static List<String> shuffledNames() {
        List<String> names = new ArrayList<>(NAMES);
        Collections.shuffle(names);
        return names;
    }

    /**
     * Threads playing the computers' seats, for every table at once. Their
     * steps are short and mostly wait between, so two carry hundreds of
     * tables; the second keeps one long think from holding up the rest.
     */
    public static final int THREADS = 2;

    /** How long after its clock starts it cuts, in milliseconds. */
    public static final int CUT_MIN_MS = 2_000;
    public static final int CUT_MAX_MS = 3_000;

    /** How long it takes over a bid. */
    public static final int BID_MIN_MS = 1_500;
    public static final int BID_MAX_MS = 2_500;

    /** How long it takes over a card. */
    public static final int CARD_MIN_MS = 1_200;
    public static final int CARD_MAX_MS = 2_200;
    /** The first card of a hand: after the last three cards are dealt and seen. */
    public static final int FIRST_CARD_MIN_MS = 4_000;
    public static final int FIRST_CARD_MAX_MS = 5_000;

    /** If a step fails, how long before it looks at the table again. */
    public static final int RETRY_MS = 1_500;

    /**
     * How long a table must have waited for people before computers may fill
     * it: the game then counts for the rank. The screen asks at 15 seconds; a
     * second or two is allowed for the time the request takes.
     */
    public static final Duration FILL_AFTER = Duration.ofSeconds(13);

    /** Said to a player asking for computers at a table that has not waited. */
    public static final String FILL_TOO_SOON =
            "Местата се запълват с компютри, когато масата не се запълва с хора.";
}
