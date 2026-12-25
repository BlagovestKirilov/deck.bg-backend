package bg.deck.santase.service;

import bg.deck.common.scheduler.StartGate;
import bg.deck.santase.model.SantaseGame;
import bg.deck.santase.model.SantaseGameState;
import bg.deck.santase.model.SantaseSeat;
import bg.deck.santase.model.dto.CardDTO;
import bg.deck.santase.model.response.GameStateResponse;
import bg.deck.santase.util.CardMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import bg.deck.common.service.WebSocketService;

@RequiredArgsConstructor
@Service
public class WebSocketUtilService {
    private final WebSocketService webSocketService;
    private final CardMapper cardMapper;
    private final StartGate startGate;

    public void updateGameState(
            SantaseGame game,
            String username,
            String trickWinnerUsername,
            int trickFirstPlayerScore,
            int trickSecondPlayerScore
    ) {
        GameStateResponse response = buildBaseGameStateResponse(game, username)
                .toBuilder()
                .trickWinnerUsername(trickWinnerUsername)
                .trickFirstPlayerScore(trickFirstPlayerScore)
                .trickSecondPlayerScore(trickSecondPlayerScore)
                .build();

        webSocketService.notifyGameUpdate(game.getId().toString(), username, response);
    }

    public void updateGameState(SantaseGame game) {
        List<String> players = List.of(game.getFirstPlayer().getUsername(),
                game.getSecondPlayer().getUsername());

        for (String player : players) {
            GameStateResponse response = buildBaseGameStateResponse(game, player);
            webSocketService.notifyGameUpdate(game.getId().toString(), player, response);
        }
    }

    /**
     * Both cards of a trick on the table, and whose it is. Sent before the
     * trick is taken, so both screens can ring the winning card while the
     * two are still out.
     */
    public void updateGameStateWithTrickTaker(SantaseGame game, String takenBy) {
        for (SantaseSeat player : List.of(game.getFirstPlayer(), game.getSecondPlayer())) {
            GameStateResponse response = buildBaseGameStateResponse(game, player.getUsername())
                    .toBuilder()
                    .trickTakenBy(takenBy)
                    .build();
            webSocketService.notifyGameUpdate(game.getId().toString(), player.getUsername(), response);
        }
    }

    public void updateGameStateWithTrickWinner(SantaseGame game, String trickWinner) {
        List<SantaseSeat> players = List.of(game.getFirstPlayer(), game.getSecondPlayer());

        for (SantaseSeat player : players) {
            String username = player.getUsername();

            GameStateResponse response = buildBaseGameStateResponse(game, username)
                    .toBuilder()
                    .trickWinnerUsername(trickWinner)
                    .trickFirstPlayerScore(game.getFirstPlayer().getScore())
                    .trickSecondPlayerScore(game.getSecondPlayer().getScore())
                    .build();

            webSocketService.notifyGameUpdate(game.getId().toString(), username, response);
        }
    }

    public void updateGameState(SantaseGame game, String username) {
        GameStateResponse response = buildBaseGameStateResponse(game, username);
        webSocketService.notifyGameUpdate(game.getId().toString(), username, response);
    }


    private GameStateResponse buildBaseGameStateResponse(SantaseGame game, String username) {
        SantaseSeat player = game.getPlayerByUsername(username);
        SantaseSeat opponentPlayer = game.getOpponent(player);

        SantaseGameState state = game.getState();
        // While the game waits for its players no clock runs, so none is sent.
        boolean starting = startGate.isHeld(game.getId());
        boolean opponentsClock = !starting && game.getWinner() == null && state.isInTurn(opponentPlayer)
                && state.getNextMoveTime() != null;

        CardDTO playedCard = cardMapper.toDTO(player.getPlayedCard());

        CardDTO opponentPlayedCard = cardMapper.toDTO(opponentPlayer.getPlayedCard());

        List<CardDTO> deck = cardMapper.toDTO(player.getHand());

        return GameStateResponse.builder()
                .gameId(game.getId().toString())
                .deck(deck)
                .trumpCard(cardMapper.toDTO(state.getTrumpCard()))
                .playedCard(playedCard)
                .opponentPlayedCard(opponentPlayedCard)
                .opponentPlayerCardsCount(opponentPlayer.getHand().size())
                .firstPlayerUsername(game.getFirstPlayer().getUsername())
                .firstPlayerResult(game.getFirstPlayer().getResult())
                .secondPlayerUsername(game.getSecondPlayer().getUsername())
                .secondPlayerResult(game.getSecondPlayer().getResult())
                .firstPlayerTricks(game.getFirstPlayer().getTricks())
                .secondPlayerTricks(game.getSecondPlayer().getTricks())
                .remainingCardsCount(state.getDeck().size())
                .isOnTurn(state.isInTurn(player))
                .isClosed(state.isClosed())
                .winnerUsername(game.getWinner() != null ? game.getWinner().getUsername() : null)
                .surrenderPlayerUsername(game.getSurrenderPlayer() != null ? game.getSurrenderPlayer().getUsername() : null)
                .bonus(player.getBonus())
                .opponentPlayerBonus(opponentPlayer.getBonus())
                .inactivityCount(player.getInactivityCount())
                .nextMoveTimeInSeconds(!starting && state.isInTurn(player) ?
                        Math.toIntExact(Duration.between(Instant.now(), state.getNextMoveTime()).getSeconds()) : null)
                .opponentTurnStartedAt(opponentsClock ? state.turnStartedAt() : null)
                .opponentDeadline(opponentsClock ? state.getNextMoveTime() : null)
                .opponentBot(opponentPlayer.isBot())
                .friendly(game.isFriendly())
                .awaitingCut(state.isAwaitingCut())
                .cutAt(state.getCutAt())
                .dealNumber(state.getDealNumber())
                .cutStartedAt(starting ? null : state.cutStartedAt())
                .cutDeadline(starting ? null : state.cutDeadline())
                .starting(starting)
                .noShow(noShowAt(game))
                .build();
    }

    /** Who did not come to this game, or null when everyone did. */
    private List<String> noShowAt(SantaseGame game) {
        Set<String> absent = startGate.absentFrom(game.getId());
        return absent.isEmpty() ? null : List.copyOf(absent);
    }
}
