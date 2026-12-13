package bg.deck.tabla.controller;

import bg.deck.common.model.request.ReactionRequest;
import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.tabla.model.request.MoveRequest;
import bg.deck.tabla.service.TablaService;
import bg.deck.tabla.bot.TablaBotGames;
import bg.deck.common.service.GuestPlayService;
import bg.deck.common.util.AuthenticatedUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Обикновена табла.
 *
 * <p>Mirrors {@code SantaseController}: every endpoint returns 202 with an empty
 * body and all real output is pushed over STOMP, so both games behave the same
 * way from the client's point of view.
 */
@RequiredArgsConstructor
@RequestMapping("/tabla")
@RestController
public class TablaController {

    private final TablaService tablaService;
    private final TablaBotGames tablaBotGames;
    private final GuestPlayService guestPlayService;

    @PostMapping("/search")
    public ResponseEntity<Void> search() {
        tablaService.searchGame();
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
        tablaService.cancelSearch(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /**
     * The screen is connected and has shown who is playing whom: a new game
     * starts once both players have said so.
     */
    @PostMapping("/ready")
    public ResponseEntity<Void> ready() {
        tablaService.ready(AuthenticatedUser.username());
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
        tablaBotGames.start(AuthenticatedUser.username(), ranked);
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
        return tablaService.resumeActiveGame()
                .map(id -> ResponseEntity.ok(SearchGameResponse.started(id)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/state")
    public ResponseEntity<Void> state() {
        tablaService.getState();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/opening-throw")
    public ResponseEntity<Void> openingThrow() {
        tablaService.openingThrow();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/roll")
    public ResponseEntity<Void> roll() {
        tablaService.roll();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/move")
    public ResponseEntity<Void> move(@Valid @RequestBody MoveRequest request) {
        tablaService.move(request);
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/undo")
    public ResponseEntity<Void> undo() {
        tablaService.undo();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/confirm")
    public ResponseEntity<Void> confirm() {
        tablaService.confirm();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/react")
    public ResponseEntity<Void> react(@Valid @RequestBody ReactionRequest request) {
        tablaService.react(request.reaction());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/surrender")
    public ResponseEntity<Void> surrender() {
        tablaService.surrender();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/inactivity")
    public ResponseEntity<Void> inactivity() {
        tablaService.reportInactivity();
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/extend-time")
    public ResponseEntity<Void> extendTime() {
        tablaService.extendTime();
        return ResponseEntity.accepted().build();
    }
}
