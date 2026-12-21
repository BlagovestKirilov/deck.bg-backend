package bg.deck.belot.controller;

import bg.deck.common.model.request.ReactionRequest;
import bg.deck.belot.model.request.BelotBidRequest;
import bg.deck.belot.model.request.BelotCutRequest;
import bg.deck.belot.model.request.BelotPlayRequest;
import bg.deck.belot.model.response.BelotProfileResponse;
import bg.deck.belot.model.response.BelotStateResponse;
import bg.deck.belot.service.BelotPlayerService;
import bg.deck.belot.service.BelotStatsService;
import bg.deck.belot.service.BelotService;
import bg.deck.belot.bot.BelotBotConstants;
import org.springframework.web.bind.annotation.RequestParam;
import bg.deck.common.service.GuestPlayService;
import bg.deck.common.util.AuthenticatedUser;
import bg.deck.common.util.RankLadder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Belot, over HTTP for the asking and STOMP for the answering.
 *
 * <p>Every endpoint answers 202 with an empty body, exactly as сантасе and
 * табла do: what the player is waiting for is their own view of the table, and
 * that arrives on {@code /topic/belot/{gameId}/{username}} — where the other
 * three players' views cannot follow it.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/belot")
public class BelotController {

    private final BelotService belotService;
    private final BelotPlayerService belotPlayerService;
    private final BelotStatsService belotStatsService;
    private final GuestPlayService guestPlayService;

    /** Sit down: at the table this player already has, or at one short of four. */
    /**
     * A table with the computer at it: practice - you and three computers -
     * or, with {@code fill=true}, your yes to computers in the free seats of
     * the table you are waiting at, filled once everyone at it has said yes.
     * Practice does not count for the rank; a filled table does, and is
     * refused before the table has really waited. The state is the answer, as
     * it is to a search.
     */
    @PostMapping("/search-bot")
    public ResponseEntity<Void> searchBot(@RequestParam(name = "fill", defaultValue = "false") boolean fill) {
        // A guest plays the computer for practice only - never for a rank or
        // at a table of people - and only while there is room for one more.
        if (AuthenticatedUser.isGuest()) {
            guestPlayService.requireRoomFor(fill);
        }
        belotService.searchWithComputers(AuthenticatedUser.username(), fill, BelotBotConstants.shuffledNames());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/search")
    public ResponseEntity<Void> search() {
        belotService.search(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /**
     * My view of my table — opening the screen, a reload, or a socket that
     * dropped. 200 with the view, which also goes out on the socket; 204 when
     * the player is at no table, which is how the screen knows to offer a
     * search rather than wait for one.
     */
    @GetMapping("/state")
    public ResponseEntity<BelotStateResponse> state() {
        return belotService.sendState(AuthenticatedUser.username())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Pass, bid, contra or recontra, when the bidding reaches this player. */
    @PostMapping("/bid")
    public ResponseEntity<Void> bid(@Valid @RequestBody BelotBidRequest request) {
        belotService.bid(AuthenticatedUser.username(), request);
        return ResponseEntity.accepted().build();
    }

    /** Cut the deck, when this player is the one on the dealer's left. */
    @PostMapping("/cut")
    public ResponseEntity<Void> cut(@Valid @RequestBody BelotCutRequest request) {
        belotService.cut(AuthenticatedUser.username(), request);
        return ResponseEntity.accepted().build();
    }

    /** Put a card on the table, when it is this player’s turn. */
    @PostMapping("/play")
    public ResponseEntity<Void> play(@Valid @RequestBody BelotPlayRequest request) {
        belotService.play(AuthenticatedUser.username(), request);
        return ResponseEntity.accepted().build();
    }

    /**
     * The screen is connected and has shown who sits where: a new table
     * starts once everyone at it has said so.
     */
    @PostMapping("/ready")
    public ResponseEntity<Void> ready() {
        belotService.ready(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /**
     * This player's clock has reached nought — act for whoever is out of time.
     *
     * <p>Only a nudge: the server checks its own deadline, and does nothing
     * if the turn has not run out.
     *
     * <p>Four screens and the server's own timer all report the same
     * deadline, so two of them acting on one turn at once is ordinary. The
     * second is refused by the unique place every bid and card has, and that
     * refusal is the answer "already done" — not a failure worth a 500 and a
     * stack trace in the log.
     */
    @PostMapping("/timeout")
    public ResponseEntity<Void> timeout() {
        try {
            belotService.timeUp(AuthenticatedUser.username());
        } catch (DataIntegrityViolationException alreadyTaken) {
            // Somebody else acted for that seat a moment earlier.
        }
        return ResponseEntity.accepted().build();
    }

    /**
     * Give up the game. It is given up for the pair, not for one seat.
     *
     * <p>No body: the seat comes from the token, as everywhere else here.
     */
    /** Get up from a table that is still waiting for its fourth player. */
    @PostMapping("/leave")
    public ResponseEntity<Void> leave() {
        belotService.leave(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/react")
    public ResponseEntity<Void> react(@Valid @RequestBody ReactionRequest request) {
        belotService.react(AuthenticatedUser.username(), request.reaction());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/surrender")
    public ResponseEntity<Void> surrender() {
        belotService.surrender(AuthenticatedUser.username());
        return ResponseEntity.accepted().build();
    }

    /** This player’s belot record. The profile page asks santase separately. */
    @GetMapping("/profile")
    public ResponseEntity<BelotProfileResponse> profile() {
        var stats = belotStatsService.of(AuthenticatedUser.username());
        return ResponseEntity.ok(new BelotProfileResponse(
                stats.getGames(),
                stats.getWins(),
                stats.getLosses(),
                stats.getRank().name(),
                RankLadder.placementGamesRemaining(stats.getGames())));
    }

    /**
     * Proves the seam end to end: a real session reaches belot, and belot
     * writes to its own schema and nowhere else.
     */
    @GetMapping("/ping")
    public ResponseEntity<Void> ping() {
        belotPlayerService.ensureKnown(AuthenticatedUser.username());
        return ResponseEntity.noContent().build();
    }
}
