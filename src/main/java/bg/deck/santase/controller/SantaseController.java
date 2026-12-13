package bg.deck.santase.controller;

import bg.deck.common.model.request.ReactionRequest;
import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.santase.model.request.CardRequest;
import bg.deck.santase.model.request.SantaseCutRequest;
import bg.deck.santase.service.SantaseService;
import bg.deck.santase.bot.SantaseBotGames;
import bg.deck.common.service.GuestPlayService;
import bg.deck.common.util.AuthenticatedUser;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RequestMapping("/santase")
@RestController
public class SantaseController {

    private final SantaseService santaseService;
    private final SantaseBotGames santaseBotGames;
    private final GuestPlayService guestPlayService;

    @PostMapping("/search")
    public ResponseEntity<Void> searchGame() {
        santaseService.searchGame();
        return ResponseEntity.accepted().build();
    }

    /**
     * Stops this player's search: they leave the queue at once. A game that
     * was found a moment before is not undone - it is announced as usual.
     *
     * <p>Asked for by the screen's own button rather than left to the socket
     * closing: that is answered by username, late, and could take a search
     * started again in the meantime off the queue with it.
     */
    @PostMapping("/cancel-search")
    public ResponseEntity<Void> cancelSearch() {
        santaseService.cancelSearchGame(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /**
     * The screen is connected and has shown who is playing whom: a new game
     * starts once both players have said so.
     */
    @PostMapping("/ready")
    public ResponseEntity<Void> ready() {
        santaseService.ready(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /**
     * A game against the computer: practice, which counts for nothing, or -
     * {@code ranked=true}, for a player who has searched for a while and
     * nobody came - one that counts for the rank. The game is announced on the
     * search topic, as any found game is.
     */
    @PostMapping("/search-bot")
    public ResponseEntity<Void> searchBot(@RequestParam(name = "ranked", defaultValue = "false") boolean ranked) {
        // A guest plays the computer for practice only - never for a rank or
        // at a table of people - and only while there is room for one more.
        if (AuthenticatedUser.isGuest()) {
            guestPlayService.requireRoomFor(ranked);
        }
        santaseBotGames.start(AuthenticatedUser.username(), ranked);
        return ResponseEntity.accepted().build();
    }

    /**
     * The game this player is already in, if any: 200 with its id — the same
     * answer the search topic gives — or 204 when there is none and the screen
     * offers a search. The id goes on the search topic as well, for a client
     * from before it was in the answer.
     */
    @GetMapping("/active")
    public ResponseEntity<SearchGameResponse> active() {
        return santaseService.resumeActiveGame()
                .map(id -> ResponseEntity.ok(SearchGameResponse.started(id)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/state")
    public ResponseEntity<Void> state() {
        santaseService.getGameState();
        return ResponseEntity.accepted().build();
    }

    /** Cut the deck of a new deal, when this player leads it. */
    @PostMapping("/cut")
    public ResponseEntity<Void> cut(@Valid @RequestBody SantaseCutRequest request) {
        santaseService.cut(request.at());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/play-card")
    public ResponseEntity<Void> playCard(@Valid @RequestBody CardRequest cardRequest) {
        santaseService.playCard(cardRequest);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/announce")
    public ResponseEntity<Void> announceCombination(@Valid @RequestBody CardRequest cardRequest) {
        santaseService.announceCombination(cardRequest);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/close-deck")
    public ResponseEntity<Void> closeDeck() {
        santaseService.closeDeck();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/replace-card")
    public ResponseEntity<Void> replaceCard() {
        santaseService.replaceCard();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/finish-deal")
    public ResponseEntity<Void> finishDeal() {
        santaseService.finishDeal();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/react")
    public ResponseEntity<Void> react(@Valid @RequestBody ReactionRequest request) {
        santaseService.react(request.reaction());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/surrender")
    public ResponseEntity<Void> surrender() {
        santaseService.surrender();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/inactivity")
    public ResponseEntity<Void> inactivity() {
        santaseService.inactivity();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/extend-time")
    public ResponseEntity<Void> extendTime() {
        santaseService.extendNextMoveTime();
        return ResponseEntity.accepted().build();
    }
}
