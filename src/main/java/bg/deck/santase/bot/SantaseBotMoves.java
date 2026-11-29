package bg.deck.santase.bot;

import bg.deck.santase.model.Card;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.service.SantaseDealService;
import bg.deck.santase.service.SantaseService;
import bg.deck.santase.service.SantaseTableService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static bg.deck.santase.bot.SantaseBotCards.ALL;
import static bg.deck.santase.bot.SantaseBotCards.NONE;
import static bg.deck.santase.bot.SantaseBotCards.bit;
import static bg.deck.santase.bot.SantaseBotCards.code;
import static bg.deck.santase.bot.SantaseBotCards.maskOf;

/**
 * The computer's actions at one game, one at a time: exchange the nine, close
 * the deck, announce, say 66, play a card. Each goes through the same
 * {@link SantaseService} methods a player's request does, so it is checked by
 * the same rules and shown at the table the same way.
 *
 * <p>A bean of its own so each action runs in its own transaction, called
 * from {@link SantaseBotPlayer}'s scheduler.
 */
@Component
public class SantaseBotMoves {

    private final SantaseService santaseService;
    private final SantaseTableService santaseTableService;
    private final SantaseBotMemory memory;
    private final Random random = new Random();

    public SantaseBotMoves(SantaseService santaseService, SantaseTableService santaseTableService,
                           SantaseBotMemory memory) {
        this.santaseService = santaseService;
        this.santaseTableService = santaseTableService;
        this.memory = memory;
    }

    /** True when this game has a computer seat whose turn it is. */
    @Transactional(readOnly = true)
    public boolean mustAct(UUID gameId) {
        return santaseTableService.findGameById(gameId)
                .map(game -> botSeatOf(game).filter(bot -> mustAct(game, bot)).isPresent())
                .orElse(false);
    }

    /**
     * How long the computer waits before it first acts on a turn that has just
     * come to it: longest at a new deal, whose result is read first; after a
     * trick, before it leads, long enough to see the trick taken; less when it
     * answers a card.
     */
    @Transactional(readOnly = true)
    public long firstPause(UUID gameId) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        SantaseGame game = santaseTableService.findGameById(gameId).orElse(null);
        Optional<SantaseSeat> bot = game == null ? Optional.empty() : botSeatOf(game);
        if (bot.isPresent() && game.getState().getFirstTurnPlayer().equals(bot.get())) {
            boolean freshDeal = game.getState().getDeck().size() == SantaseBotConstants.FULL_DECK;
            return freshDeal
                    ? r.nextLong(SantaseBotConstants.NEW_DEAL_MIN_MS, SantaseBotConstants.NEW_DEAL_MAX_MS + 1L)
                    : r.nextLong(SantaseBotConstants.TRICK_MIN_MS, SantaseBotConstants.TRICK_MAX_MS + 1L);
        }
        return r.nextLong(SantaseBotConstants.THINK_MIN_MS, SantaseBotConstants.THINK_MAX_MS + 1L);
    }

    /**
     * Does the computer's next action at this game, if it has one.
     *
     * @return how long to wait before its next action, in milliseconds, or 0
     *         when it has nothing more to do
     */
    @Transactional
    public long step(UUID gameId) {
        SantaseGame game = santaseTableService.findGameById(gameId).orElse(null);
        if (game == null) {
            return 0;
        }
        Optional<SantaseSeat> seat = botSeatOf(game);
        if (seat.isEmpty() || !mustAct(game, seat.get())) {
            forgetIfOver(game);
            return 0;
        }
        SantaseSeat bot = seat.get();
        int deckBefore = game.getState().getDeck().size();
        boolean closedBefore = game.getState().isClosed();

        // A new deal: cut first. Where is chance, as anyone's cut is; then the
        // deal is played out on the player's screen before it leads.
        if (game.getState().isAwaitingCut()) {
            santaseService.cutFor(game, bot, SantaseDealService.anyCutPlace());
            return ThreadLocalRandom.current().nextLong(
                    SantaseBotConstants.AFTER_CUT_MIN_MS, SantaseBotConstants.AFTER_CUT_MAX_MS + 1L);
        }

        SantaseBotDecision decision = SantaseBotBrain.decide(viewOf(game, bot), random);
        switch (decision.kind()) {
            case DECLARE -> santaseService.finishDealFor(game, bot);
            case EXCHANGE -> santaseService.replaceCardFor(game, bot);
            case CLOSE -> santaseService.closeDeckFor(game, bot);
            case ANNOUNCE -> santaseService.announceFor(game, bot, cardIn(bot, decision.card()).getId());
            case PLAY -> santaseService.playCardFor(game, bot, cardIn(bot, decision.card()).getId());
        }

        if (game.getWinner() != null || !mustAct(game, bot)) {
            forgetIfOver(game);
            return 0;
        }
        return pauseAfter(decision.kind(), game, deckBefore, closedBefore);
    }

    /**
     * After an announcement, an exchange or a close it plays on at once; after
     * a trick it takes it in, and after a deal it lets the result be read.
     */
    private static long pauseAfter(SantaseBotActionKind kind, SantaseGame game, int deckBefore, boolean closedBefore) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        SantaseGameState state = game.getState();
        boolean newDeal = state.getDeck().size() == SantaseBotConstants.FULL_DECK
                && (deckBefore != SantaseBotConstants.FULL_DECK || closedBefore);
        if (kind == SantaseBotActionKind.DECLARE || newDeal) {
            return r.nextLong(SantaseBotConstants.NEW_DEAL_MIN_MS, SantaseBotConstants.NEW_DEAL_MAX_MS + 1L);
        }
        if (kind == SantaseBotActionKind.PLAY) {
            return r.nextLong(SantaseBotConstants.TRICK_MIN_MS, SantaseBotConstants.TRICK_MAX_MS + 1L);
        }
        return r.nextLong(SantaseBotConstants.STEP_MIN_MS, SantaseBotConstants.STEP_MAX_MS + 1L);
    }

    /**
     * What the computer sees: its own cards, the trump, the card led, both
     * scores - and, as a player who remembers every card would, which cards it
     * has not seen.
     */
    SantaseBotView viewOf(SantaseGame game, SantaseSeat bot) {
        SantaseGameState state = game.getState();
        SantaseSeat opponent = game.getOpponent(bot);
        List<Card> deck = state.getDeck();

        int hand = maskOf(bot.getHand());
        int playable = maskOf(bot.getHand().stream().filter(c -> !Boolean.FALSE.equals(c.getIsPlayable())).toList());
        boolean leading = state.getFirstTurnPlayer().equals(bot);
        int led = !leading && opponent.getPlayedCard() != null ? code(opponent.getPlayedCard()) : NONE;
        int trumpCard = code(state.getTrumpCard());
        int faceUp = deck.isEmpty() ? NONE : trumpCard;
        boolean closed = state.isClosed();

        int unseen;
        if (!closed) {
            // The opponent's hand and the deck, less the trump card face up.
            unseen = maskOf(opponent.getHand()) | maskOf(deck);
            if (faceUp != NONE) {
                unseen &= ~bit(faceUp);
            }
        } else {
            int opponentHand = maskOf(opponent.getHand());
            unseen = memory.putAside(game.getId()).stream()
                    .map(aside -> opponentHand | aside)
                    // Not remembered after a restart: everything it does not hold or see.
                    .findFirst().orElse(ALL & ~hand & ~(led == NONE ? 0 : bit(led)));
            unseen &= ~bit(trumpCard);
        }

        return new SantaseBotView(
                hand,
                playable,
                unseen,
                opponent.getHand().size(),
                state.getTrumpCard().getSuit().ordinal(),
                faceUp,
                deck.size(),
                closed,
                closed && bot.equals(state.getClosedByPlayer()),
                leading,
                led,
                scoreOf(bot),
                scoreOf(opponent),
                !Boolean.TRUE.equals(bot.getIsBlanked()),
                !Boolean.TRUE.equals(opponent.getIsBlanked()),
                bot.isAnnounced());
    }

    private static int scoreOf(SantaseSeat seat) {
        return seat.getScore() == null ? 0 : seat.getScore();
    }

    private static Card cardIn(SantaseSeat bot, int card) {
        return bot.getHand().stream()
                .filter(c -> code(c) == card)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("The computer chose a card it does not hold"));
    }

    private void forgetIfOver(SantaseGame game) {
        if (game.getWinner() != null) {
            memory.forget(game.getId());
        }
    }

    private static boolean mustAct(SantaseGame game, SantaseSeat bot) {
        return game.getWinner() == null && game.getState().isInTurn(bot);
    }

    private static Optional<SantaseSeat> botSeatOf(SantaseGame game) {
        if (game.getFirstPlayer().isBot()) {
            return Optional.of(game.getFirstPlayer());
        }
        return game.getSecondPlayer().isBot() ? Optional.of(game.getSecondPlayer()) : Optional.empty();
    }
}
