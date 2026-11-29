package bg.deck.common.constant;

import lombok.experimental.UtilityClass;

@UtilityClass
public class RankingConstants {
    public static final int PLACEMENT_GAMES = 10;
    public static final int K_PLACEMENT = 40;
    public static final int K_RANKED = 24;
    public static final int BRONZE_THRESHOLD = 1400;
    public static final int SILVER_THRESHOLD = 1550;
    public static final int GOLD_THRESHOLD = 1700;
    public static final int PLATINUM_THRESHOLD = 1900;
    public static final int DIAMOND_THRESHOLD = 2100;

    /**
     * What a computer opponent counts as in a ranked game: the middle of
     * Silver, an average player. It has no record of its own. Beating it is
     * worth something to a player below it and almost nothing to one well
     * above, so a rank cannot be farmed against it.
     */
    public static final int BOT_RATING = 1475;
}
