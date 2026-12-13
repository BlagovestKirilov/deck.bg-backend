package bg.deck.common.constant;

import lombok.experimental.UtilityClass;

@UtilityClass
public class ExceptionConstants {

    /**
     * Said to a player whose move arrived after the table moved on. The same
     * words as the optimistic-lock answer, because it is the same thing from
     * the player's side: what they tapped is no longer there to tap.
     */
    public static final String DECK_NOT_CUT = "\u0422\u0435\u0441\u0442\u0435\u0442\u043e \u043e\u0449\u0435 \u043d\u0435 \u0435 \u0446\u0435\u043f\u0435\u043d\u043e.";
    public static final String DECK_ALREADY_CUT = "\u0422\u0435\u0441\u0442\u0435\u0442\u043e \u0432\u0435\u0447\u0435 \u0435 \u0446\u0435\u043f\u0435\u043d\u043e.";
    public static final String MOVE_NO_LONGER_LEGAL = "\u0425\u043e\u0434\u044a\u0442 \u0432\u0435\u0447\u0435 \u043d\u0435 \u0435 \u0432\u044a\u0437\u043c\u043e\u0436\u0435\u043d.";
    public static final String INVALID_CREDENTIALS = "Invalid credentials provided for username %s.";
    public static final String INVALID_TOKEN = "Invalid token.";
    public static final String INVALID_LINK = "Invalid or expired link.";
    public static final String USERNAME_ALREADY_EXISTS = "Username '%s' already exists.";
    public static final String TOO_MANY_ATTEMPTS_MESSAGE = "Too many attempts. Try again later.";
    public static final String INCORRECT_CREDENTIALS_MESSAGE = "Username or password is incorrect.";
    public static final String VALIDATION_ERROR_TITLE = "Validation Error.";
    public static final String INTERNAL_SERVER_ERROR_MESSAGE = "An unexpected error occurred.";
    public static final String LOG_FORMAT_SECURITY = "{} | IP: {} | Path: {}.";
    public static final String LOG_FORMAT_ERROR = "ERROR: {} | Path: {} | Details: {}.";
    public static final String LOG_FORMAT_UNHANDLED = "UNHANDLED EXCEPTION: IP: {} | Path: {} | {} at {}.";
    public static final String COMMA_DELIMITER = ", ";
    public static final String VALIDATION_DETAILS_FORMAT = "%s: %s";
    public static final String USER_NOT_PART_OF_GAME = "User: %s is not part of this game.";
    public static final String PLAYER_NOT_IN_TURN = "Player: %s is not in turn.";
    public static final String PLAYER_NOT_FIRST_IN_TURN = "Player: %s is not first in turn.";
    public static final String CARD_NOT_FOUND = "Card not found in player %s hand.";

    /* Friends and challenges: said to the player, so in Bulgarian. */
    public static final String FRIEND_NOT_FOUND = "Няма играч с това име.";
    public static final String FRIEND_SELF = "Не можете да добавите себе си.";
    public static final String FRIEND_ALREADY = "Вече сте приятели.";
    public static final String FRIEND_ALREADY_ASKED = "Поканата за приятелство вече е изпратена.";
    public static final String FRIEND_REQUEST_GONE = "Поканата за приятелство вече не е активна.";
    public static final String FRIEND_ASKED_TOO_SOON = "%s отказа поканата ви. Можете да опитате отново след %d дни.";
    public static final String FRIEND_NOT_A_FRIEND = "Този играч не е ваш приятел.";
    public static final String CHALLENGE_NOT_FRIENDS = "Можете да каните само приятели.";
    public static final String CHALLENGE_YOU_ARE_PLAYING = "Вече сте в игра.";
    public static final String CHALLENGE_OFFLINE = "%s не е на линия.";
    public static final String CHALLENGE_BUSY = "%s в момента играе.";
    public static final String CHALLENGE_ALREADY_OPEN = "Вече има отворена покана за игра.";
    public static final String CHALLENGE_GONE = "Поканата за игра вече не е активна.";
    public static final String CHALLENGE_GAME_UNKNOWN = "На тази игра не може да се кани.";
    public static final String GAME_NOT_STARTED = "Играта още не е започнала.";
    public static final String CHALLENGE_PLAYER_BUSY = "Някой от двамата вече е в игра.";
    public static final String TABLE_SEATS_DISTINCT = "Изберете трима различни приятели.";
    public static final String TABLE_GONE = "Поканата за масата вече не е активна.";
    public static final String TABLE_NOT_HOST = "Само поканилият може да променя масата.";
    public static final String TABLE_SEAT_TAKEN = "Това място вече е заето.";
    public static final String TABLE_PLAYER_INVITED = "%s вече има отворена покана за игра.";
    public static final String TABLE_PLAYER_BUSY = "Някой от четиримата вече е в игра.";
    public static final String CARD_NOT_FOUND_FOR_REPLACING = "Card not found for replacing for player %s.";
    public static final String NO_ACTIVE_GAME = "No active game found for %s.";
    public static final String DECK_SIZE_EXCEPTION = "Deck size must be greater than %s and less than %s.";
    public static final String CARD_NOT_PLAYABLE = "Card not playable.";
    public static final String EMAIL_CONFIRMATION_NOT_FOUND = "Email confirmation with token %s does not found.";
    public static final String USER_NOT_FOUND = "User not found: %s";
    public static final String SAME_PASSWORD = "New password must be different.";
    public static final String EMAIL_NOT_CONFIRMED = "Email %s is not confirmed.";
    public static final String PLAYER_SURRENDERED_DUE_TO_INACTIVITY = "Player surrendered due to repeated inactivity.";
    public static final String TYPE_MISMATCH_TITLE = "Invalid parameter";
    public static final String UNREADABLE_BODY_TITLE = "Malformed request body";
    public static final String PARAMETER_TYPE_MISMATCH = "Parameter '%s' must be of type %s";
    public static final String UNKNOWN = "unknown";
    public static final String SITE_CLOSED =
            "Правим профилактика на DECK.bg. Опитай отново след няколко минути.";
    /** The client knows this one: it shows its own popup for it. */
    public static final String EMAIL_LIMIT = "Email limit reached.";
    /** Also known to the client: an email to the address went out under a minute ago. */
    public static final String EMAIL_TOO_SOON = "Email too soon.";
    /** In the 429 for EMAIL_LIMIT: when the next email may go, ISO-8601. */
    public static final String AVAILABLE_AT = "availableAt";
    public static final String GUESTS_FULL = "В момента играят много гости. Опитай пак след малко или се регистрирай.";
    public static final String GUEST_NOT_ALLOWED = "Като гост играеш само срещу компютъра. Регистрирай се, за да играеш срещу хора.";
    public static final String NEW_GAMES_STOPPED =
            "Правим профилактика на DECK.bg. Започнатите игри продължават, а нова ще можеш да започнеш след няколко минути.";
}
