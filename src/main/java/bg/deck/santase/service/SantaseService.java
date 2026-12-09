package bg.deck.santase.service;

import bg.deck.common.scheduler.StartGate;
import bg.deck.common.enums.Reaction;
import bg.deck.common.service.ReactionService;
import bg.deck.common.constant.LogConstants;
import bg.deck.santase.enums.Rank;
import bg.deck.santase.exception.CardNotFoundException;
import bg.deck.santase.exception.NoCardForReplacingException;
import bg.deck.santase.exception.NotFirstInTurnException;
import bg.deck.santase.exception.NotInTurnException;
import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.exception.PlayerInactivitySurrenderException;
import bg.deck.common.exception.UserNotPartOfGameException;
import bg.deck.santase.model.Card;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.model.request.CardRequest;
import bg.deck.common.model.response.SearchGameResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import bg.deck.santase.model.event.SantaseCardShown;
import org.springframework.context.ApplicationEventPublisher;
import bg.deck.common.service.AvailabilityService;
import bg.deck.common.util.AuthenticatedUser;
import bg.deck.common.service.WebSocketService;

@Log4j2
@RequiredArgsConstructor
@Service
public class SantaseService {

    /** The game's code: in the availability table, on the profile, and in the search topic. */
    public static final String SANTASE = "SANTASE";

    private final WebSocketService webSocketService;
    private final WebSocketUtilService webSocketUtilService;
    private final SantaseTableService santaseTableService;
    private final SantaseSeatService santaseSeatService;
    private final SantaseDealService santaseDealService;
    private final SantaseTurnTimer santaseTurnTimer;
    private final AvailabilityService availabilityService;
    private final ReactionService reactionService;
    private final ApplicationEventPublisher events;
    private final StartGate startGate;

    private final Queue<String> matchQueue = new ConcurrentLinkedQueue<>();
    /** When each player in the queue joined it - what a ranked game against the computer is offered after. */
    private final Map<String, Instant> searchingSince = new ConcurrentHashMap<>();

    public void getGameState() {
        String username = AuthenticatedUser.username();

        log.info(LogConstants.GET_STATE_LOG, username);

        SantaseGame game = santaseDealService.findGameByUsername(username);

        if (!game.getFirstPlayer().getUsername().equals(username) && !game.getSecondPlayer().getUsername().equals(username)) {
            throw new UserNotPartOfGameException(username);
        }

        webSocketUtilService.updateGameState(game, username);

        log.info(LogConstants.GOT_STATE_LOG, username);
    }

    /**
     * Points a player who opens the game back at the one they are already in.
     *
     * @return the game's id, if they have one. It is also sent on their search
     *         topic, exactly as a search with a game in progress sends it, for
     *         a client that still waits for it there.
     */
    public Optional<UUID> resumeActiveGame() {
        String username = AuthenticatedUser.username();
        Optional<UUID> gameId = santaseTableService.activeGameId(username);
        gameId.ifPresent(id -> webSocketService.notifyGameSearch(username, SANTASE, SearchGameResponse.started(id)));
        return gameId;
    }

    public void searchGame() {
        String username = AuthenticatedUser.username();
        log.info(LogConstants.GAME_SEARCH_START, username);

        // Nobody joins the queue for a game they are not being offered.
        // Only the start is gated: switching сантасе off stops new games and
        // lets the tables already being played finish.
        availabilityService.requireAvailable(SANTASE, username);

        if (!santaseTableService.checkIfUserExistsAndIsAvailable(username)) {
            log.warn(LogConstants.GAME_SEARCH_USER_UNAVAILABLE, username);
            return;
        }

        if (matchQueue.contains(username)) {
            log.info(LogConstants.GAME_SEARCH_ALREADY_IN_QUEUE, username);
            webSocketService.notifyGameSearch(username, SearchGameResponse.waiting());
            return;
        }

        String waitingPlayerUsername = matchQueue.poll();

        if (waitingPlayerUsername == null) {
            matchQueue.offer(username);
            searchingSince.putIfAbsent(username, Instant.now());
            log.info(LogConstants.GAME_SEARCH_ADDED_TO_QUEUE, username);
            webSocketService.notifyGameSearch(username, SearchGameResponse.waiting());
        } else {
            searchingSince.remove(waitingPlayerUsername);
            // A fresh seat per game: player rows carry per-game mutable state.
            SantaseSeat firstPlayer = santaseSeatService.newSeatFor(username);
            SantaseSeat secondPlayer = santaseSeatService.newSeatFor(waitingPlayerUsername);

            SantaseGame newGame = santaseDealService.startGame(firstPlayer, secondPlayer);

            log.info(LogConstants.GAME_SEARCH_MATCH_FOUND,
                    firstPlayer.getUsername(),
                    secondPlayer.getUsername(),
                    newGame.getId());

            webSocketService.notifyGameSearch(List.of(firstPlayer.getUsername(), secondPlayer.getUsername()),
                    SearchGameResponse.started(newGame.getId()));
            santaseTurnTimer.start(newGame);
        }
    }

    /**
     * Two friends' game, from an accepted challenge: a game that counts for
     * neither. Either is taken out of the search queue first; a player who
     * has sat down at another game meanwhile stops it.
     *
     * @return the new game's id
     */
    public UUID startFriendly(String challenger, String challenged) {
        cancelSearchGame(challenger);
        cancelSearchGame(challenged);
        if (!santaseTableService.checkIfUserExistsAndIsAvailable(challenger)
                || !santaseTableService.checkIfUserExistsAndIsAvailable(challenged)) {
            throw new BadRequestException(ExceptionConstants.CHALLENGE_PLAYER_BUSY);
        }

        SantaseSeat firstPlayer = santaseSeatService.newSeatFor(challenged);
        SantaseSeat secondPlayer = santaseSeatService.newSeatFor(challenger);
        SantaseGame newGame = santaseDealService.startGame(firstPlayer, secondPlayer, true);
        log.info("Friendly сантасе: {} vs {} ({})", challenger, challenged, newGame.getId());

        webSocketService.notifyGameSearch(List.of(challenger, challenged), SANTASE,
                SearchGameResponse.started(newGame.getId()));
        santaseTurnTimer.start(newGame);
        return newGame.getId();
    }

    /** True while this player waits in the search queue for an opponent. */
    public boolean isSearching(String username) {
        return matchQueue.contains(username);
    }

    /** How many players are waiting for an opponent now. */
    public long searchingCount() {
        return matchQueue.size();
    }

    public void cancelSearchGame(String username) {
        log.info(LogConstants.GAME_SEARCH_CANCEL_START, username);

        boolean removed = matchQueue.remove(username);
        searchingSince.remove(username);

        if (removed) {
            log.info(LogConstants.GAME_SEARCH_CANCEL_SUCCESS, username);
        } else {
            log.info(LogConstants.GAME_SEARCH_CANCEL_NOT_IN_QUEUE, username);
        }
    }

    /** How long this player has been waiting in the queue, if they are in it. */
    public Optional<Duration> searchingFor(String username) {
        Instant since = matchQueue.contains(username) ? searchingSince.get(username) : null;
        return Optional.ofNullable(since).map(start -> Duration.between(start, Instant.now()));
    }

    /**
     * This player's screen is connected and has shown who they are playing:
     * the game starts once both have said so.
     */
    public void ready(String username) {
        santaseTableService.findActiveGame(username)
                .ifPresent(game -> startGate.ready(game.getId(), username));
    }

    /** The player cutting cuts the deck. */
    @Transactional
    public void cut(int at) {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        cutFor(game, game.getPlayerByUsername(username), at);
    }

    /**
     * A seat cuts the deck of a new deal: the player who leads it, before any
     * card is played. The player's request, or the computer's.
     */
    @Transactional
    public void cutFor(SantaseGame game, SantaseSeat player, int at) {
        if (startGate.isHeld(game.getId())) {
            throw new BadRequestException(ExceptionConstants.GAME_NOT_STARTED);
        }
        SantaseGameState state = game.getState();
        if (!state.isAwaitingCut()) {
            throw new BadRequestException(ExceptionConstants.DECK_ALREADY_CUT);
        }
        if (!state.isInTurn(player)) {
            throw new NotInTurnException(player.getUsername());
        }
        state.cut(Math.clamp(at, 2, SantaseGameState.DECK_SIZE - 2));
        log.info("{} cut the deck of game {} at {}", player.getUsername(), game.getId(), state.getCutAt());

        santaseTableService.saveGame(game);
        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void playCard(CardRequest cardRequest) {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        playCardFor(game, game.getPlayerByUsername(username), cardRequest.cardId());
    }

    /**
     * A seat plays a card from its hand. The player's own request comes here;
     * so does the computer, which plays a seat by its game rather than by a
     * signed-in name.
     */
    @Transactional
    public void playCardFor(SantaseGame game, SantaseSeat player, UUID cardId) {
        String username = player.getUsername();
        log.info(LogConstants.PLAY_CARD_START, username, cardId);
        santaseDealService.requireCut(game);
        SantaseGameState state = game.getState();

        if (!state.isInTurn(player)) {
            throw new NotInTurnException(username);
        }

        Card cardForRemoval = player.getHand().stream()
                .filter(c -> c.getId().equals(cardId))
                .filter(Card::getIsPlayable)
                .findFirst()
                .orElseThrow(() -> new CardNotFoundException(username));

        santaseDealService.removeCardFromHand(game, player, cardForRemoval);
        player.setPlayedCard(cardForRemoval);
        // On the table, for both to see.
        events.publishEvent(new SantaseCardShown(game.getId(), state.getDealNumber(), null, cardForRemoval));
        // The announced card, or another once the pair was let go: either
        // way the next lead may announce again.
        player.setAnnounced(false);
        player.getHand().forEach(card -> card.setIsPlayable(true));

        if (game.getFirstPlayer().getPlayedCard() != null && game.getSecondPlayer().getPlayedCard() != null) {
            log.info(LogConstants.PLAY_CARD_TRICK_EVALUATING,
                    game.getFirstPlayer().getPlayedCard(), game.getSecondPlayer().getPlayedCard());

            webSocketUtilService.updateGameStateWithTrickTaker(game,
                    santaseDealService.determineWinner(game).getUsername());
            santaseDealService.evaluateTrick(game);
        } else {
            log.info(LogConstants.PLAY_CARD_SUCCESS, username, cardForRemoval.getId());
            state.setInTurnPlayer(game.getOpponent(player));
        }

        santaseTableService.saveGame(game);

        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void announceCombination(CardRequest cardRequest) {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        announceFor(game, game.getPlayerByUsername(username), cardRequest.cardId());
    }

    /** A seat announces a 20 or 40 with one of its two cards: the player's request, or the computer's. */
    @Transactional
    public void announceFor(SantaseGame game, SantaseSeat player, UUID cardId) {
        String username = player.getUsername();
        log.info(LogConstants.ANNOUNCE_START, username, cardId);
        santaseDealService.requireCut(game);

        SantaseGameState state = game.getState();

        if (!state.isInTurn(player)) {
            throw new NotInTurnException(username);
        }

        if (!state.getFirstTurnPlayer().equals(player)) {
            throw new NotFirstInTurnException(username);
        }

        Card card = player.getHand().stream()
                .filter(c -> c.getId().equals(cardId))
                .findFirst()
                .orElseThrow(() -> new CardNotFoundException(username));

        if (santaseDealService.checkTwentyForty(game, player, card)) {
            log.info(LogConstants.ANNOUNCE_SUCCESS, username, player.getBonus());
            // A 20 or 40 is shown: the other of the two stays in the hand, and
            // the opponent knows it is there.
            Rank partnerRank = card.getRank() == Rank.KING ? Rank.QUEEN : Rank.KING;
            player.getHand().stream()
                    .filter(c -> c.getSuit() == card.getSuit() && c.getRank() == partnerRank)
                    .findFirst()
                    .ifPresent(partner -> events.publishEvent(
                            new SantaseCardShown(game.getId(), state.getDealNumber(), username, partner)));

            game.getState().extendNextMoveTime();
            webSocketUtilService.updateGameState(game);

            player.setBonus(null);
            santaseTableService.saveGame(game);
            santaseTurnTimer.update(game);
        }
    }

    @Transactional
    public void closeDeck() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGame(username);
        closeDeckFor(game, game.getPlayerByUsername(username));
    }

    /** A seat closes the deck: the player's request, or the computer's. */
    @Transactional
    public void closeDeckFor(SantaseGame game, SantaseSeat player) {
        String username = player.getUsername();
        log.info(LogConstants.CLOSE_DECK_START, username);
        santaseDealService.requireCut(game);
        santaseDealService.requireLeadsWithDeckOpen(game, player);

        SantaseGameState state = game.getState();
        state.getDeck().clear();
        state.setClosedByPlayer(player);
        state.extendNextMoveTime();
        santaseDealService.saveGameState(state);

        log.info(LogConstants.CLOSE_DECK_SUCCESS, username);

        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void replaceCard() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGame(username);
        replaceCardFor(game, game.getPlayerByUsername(username));
    }

    /** A seat exchanges the nine of trumps for the trump card: the player's request, or the computer's. */
    @Transactional
    public void replaceCardFor(SantaseGame game, SantaseSeat player) {
        String username = player.getUsername();
        santaseDealService.requireCut(game);
        santaseDealService.requireLeadsWithDeckOpen(game, player);
        SantaseGameState state = game.getState();

        log.info(LogConstants.REPLACE_CARD_START, username, state.getTrumpCard().getSuit());

        List<Card> playerCards = player.getHand();

        Card nineOfTrumps = playerCards.stream()
                .filter(card -> card.getRank() == Rank.NINE)
                .filter(card -> card.getSuit() == state.getTrumpCard().getSuit())
                .findFirst()
                .orElseThrow(() -> new NoCardForReplacingException(username));

        Card currentTrump = state.getTrumpCard();

        playerCards.remove(nineOfTrumps);
        playerCards.add(currentTrump);

        state.setTrumpCard(nineOfTrumps);
        // Everyone saw the trump card go into this hand.
        events.publishEvent(new SantaseCardShown(game.getId(), state.getDealNumber(), username, currentTrump));

        state.getDeck().removeLast();
        state.getDeck().addLast(nineOfTrumps);
        state.extendNextMoveTime();
        santaseDealService.saveGameState(state);
        log.info(LogConstants.REPLACE_CARD_SUCCESS, username, currentTrump.getRank());

        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void finishDeal() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        finishDealFor(game, game.getPlayerByUsername(username));
    }

    /** A seat says 66 and ends the deal: the player's request, or the computer's. */
    @Transactional
    public void finishDealFor(SantaseGame game, SantaseSeat player) {
        String username = player.getUsername();
        log.info(LogConstants.FINISH_DEAL_START, username);
        santaseDealService.requireCut(game);
        SantaseGameState state = game.getState();

        if (!state.getFirstTurnPlayer().equals(player)) {
            throw new NotFirstInTurnException(username);
        }

        if (!state.isInTurn(player)) {
            throw new NotInTurnException(username);
        }

        SantaseSeat opponentPlayer = game.getOpponent(player);
        int pointsAwarded;
        SantaseSeat trickWinner;

        if (player.getScore() >= 66) {
            boolean isBlanked = opponentPlayer.getIsBlanked();
            // The opponent closed the deck and this player reached 66 first:
            // the close failed, and a failed close costs three, as it does
            // when the cards run out short of 66.
            boolean closedByOpponent = state.isClosed() && opponentPlayer.equals(state.getClosedByPlayer());
            if (isBlanked || closedByOpponent) {
                pointsAwarded = 3;
            } else if (opponentPlayer.getScore() < 33) {
                pointsAwarded = 2;
            } else {
                pointsAwarded = 1;
            }
            player.setResult(player.getResult() + pointsAwarded);
            trickWinner = player;
        } else {
            pointsAwarded = 3;
            opponentPlayer.setResult(opponentPlayer.getResult() + pointsAwarded);
            trickWinner = opponentPlayer;
        }

        log.info(LogConstants.FINISH_DEAL_SUCCESS, trickWinner.getUsername(), pointsAwarded);

        webSocketUtilService.updateGameStateWithTrickWinner(game, trickWinner.getUsername());

        santaseDealService.prepareNewState(game, trickWinner);
        santaseTableService.saveGame(game);

        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    /** A reaction to the table: both players see it. */
    public void react(Reaction reaction) {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        reactionService.send(username,
                List.of(game.getFirstPlayer().getUsername(), game.getSecondPlayer().getUsername()), reaction);
    }

    public void surrender() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);

        if (game.getWinner() != null) {
            return;
        }

        SantaseSeat opponentPlayer = game.getOpponentPlayerByUsername(username);

        log.info(LogConstants.FINISH_GAME_SURRENDER, username, opponentPlayer.getUsername());

        game.getFirstPlayer().setPlayedCard(null);
        game.getSecondPlayer().setPlayedCard(null);
        game.getFirstPlayer().setHand(new ArrayList<>());
        game.getSecondPlayer().setHand(new ArrayList<>());

        santaseDealService.finishGame(game, opponentPlayer, true);
        log.info(
                LogConstants.FINISH_GAME,
                game.getId(),
                opponentPlayer.getUsername(),
                game.getFirstPlayer().getUsername(),
                game.getFirstPlayer().getResult(),
                game.getSecondPlayer().getUsername(),
                game.getSecondPlayer().getResult()
        );

        santaseTableService.saveGame(game);
        webSocketUtilService.updateGameState(game);
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void inactivity() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        SantaseSeat player = game.getPlayerByUsername(username);
        // No clock runs while the game waits for its players: nothing to miss.
        if (startGate.isHeld(game.getId())) {
            return;
        }

        // A report sent before the clock ran out still counts. It looks like a
        // way to buy thinking time, and it is — but only three times: the count
        // it raises is what ends the game at three. Dropping the early ones
        // instead removes that ceiling, because the client shows its Continue
        // popup on any answer that is not a refusal and /extend-time only
        // refuses once the count reaches three. Capping it properly means the
        // server telling the client whether the timeout was accepted, and
        // extend-time honouring that — a change on both sides, not here.
        int newInactivityCount = player.getInactivityCount() + 1;
        player.setInactivityCount(newInactivityCount);

        log.info(LogConstants.PLAYER_INACTIVITY_TIMEOUT, username, game.getId(), newInactivityCount);

        santaseTableService.saveGame(game);

        if (newInactivityCount == 3) {
            log.warn(LogConstants.PLAYER_FORCED_SURRENDER_BY_INACTIVITY, username, game.getId());
            throw new PlayerInactivitySurrenderException();
        }
        santaseTurnTimer.update(game);
    }

    @Transactional
    public void extendNextMoveTime() {
        String username = AuthenticatedUser.username();
        SantaseGame game = santaseDealService.findGameByUsername(username);
        SantaseSeat player = game.getPlayerByUsername(username);

        if (player.getInactivityCount() == 3) {
            log.warn(LogConstants.PLAYER_FORCED_SURRENDER_BY_INACTIVITY, username, game.getId());
            throw new PlayerInactivitySurrenderException();
        }

        SantaseGameState gameState = game.getState();
        gameState.extendNextMoveTime();

        log.info(LogConstants.EXTEND_NEXT_MOVE_TIME, username, game.getId());

        santaseTableService.saveGame(game);
        santaseTurnTimer.update(game);
        // The opponent is watching this clock burn down: a fresh budget
        // has to reach their screen, or the bar sits empty while the player
        // it belongs to still has twenty seconds.
        webSocketUtilService.updateGameState(game, game.getOpponent(player).getUsername());
    }
}
