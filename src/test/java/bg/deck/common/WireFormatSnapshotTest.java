package bg.deck.common;

import bg.deck.belot.enums.BidKind;
import bg.deck.belot.engine.Card;
import bg.deck.belot.enums.Contract;
import bg.deck.belot.enums.DealResult;
import bg.deck.belot.enums.Doubling;
import bg.deck.belot.enums.Rank;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;
import bg.deck.belot.enums.Team;
import bg.deck.belot.enums.BelotDealStatus;
import bg.deck.belot.enums.BelotForfeit;
import bg.deck.belot.enums.BelotGameStatus;
import bg.deck.belot.model.request.BelotBidRequest;
import bg.deck.belot.model.request.BelotCutRequest;
import bg.deck.belot.model.request.BelotPlayRequest;
import bg.deck.belot.model.response.BelotAnnouncement;
import bg.deck.belot.model.response.BelotBidView;
import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.model.response.BelotDealRow;
import bg.deck.belot.model.response.BelotDeclarationView;
import bg.deck.belot.model.response.BelotDeclarationsView;
import bg.deck.belot.model.response.BelotBiddingView;
import bg.deck.belot.model.response.BelotPlayView;
import bg.deck.belot.model.response.BelotProfileResponse;
import bg.deck.belot.model.response.BelotPlayedCard;
import bg.deck.belot.model.response.BelotSeatView;
import bg.deck.belot.model.response.BelotTurnView;
import bg.deck.belot.model.response.BelotStateResponse;
import bg.deck.belot.model.response.BelotTrickView;
import bg.deck.santase.model.dto.CardDTO;
import bg.deck.santase.model.request.CardRequest;
import bg.deck.common.model.request.AdminScopeRequest;
import bg.deck.common.model.request.AdminServiceRequest;
import bg.deck.common.model.request.AdminMaintenanceRequest;
import bg.deck.common.model.response.MaintenanceStatus;
import bg.deck.common.model.response.HealthResponse;
import bg.deck.common.model.response.MaintenanceResponse;
import bg.deck.common.model.dto.MaintenanceGameCount;
import bg.deck.common.model.request.ChangeForgottenPasswordRequest;
import bg.deck.common.model.request.ChangePasswordRequest;
import bg.deck.common.model.request.ConfirmDeletionRequest;
import bg.deck.common.model.request.ForgotPasswordEmailRequest;
import bg.deck.common.model.request.LoginRequest;
import bg.deck.tabla.model.request.MoveRequest;
import bg.deck.common.model.request.GuestRequest;
import bg.deck.common.model.request.RefreshRequest;
import bg.deck.common.model.request.LanguageRequest;
import bg.deck.common.model.request.RegisterRequest;
import bg.deck.common.model.request.UserDeletionRequest;
import bg.deck.common.model.response.AuthResponse;
import bg.deck.common.model.response.AvailableServicesResponse;
import bg.deck.tabla.model.dto.ComboHopDTO;
import bg.deck.common.model.response.ErrorResponse;
import bg.deck.santase.model.response.GameStateResponse;
import bg.deck.common.model.dto.GameStatsDTO;
import bg.deck.tabla.model.dto.HopDTO;
import bg.deck.tabla.model.dto.OpeningThrowDTO;
import bg.deck.common.enums.AccountRole;
import bg.deck.common.enums.Scope;
import bg.deck.common.enums.ServiceState;
import bg.deck.common.model.dto.AdminGameRecord;
import bg.deck.common.model.dto.AdminGameRow;
import bg.deck.common.model.dto.ServiceAvailability;
import bg.deck.common.model.response.AdminGameDetail;
import bg.deck.common.model.response.AdminPlayerDetail;
import bg.deck.common.model.response.AdminPlayerPage;
import bg.deck.common.model.response.AdminPlayerRow;
import bg.deck.common.model.response.ProfileResponse;
import bg.deck.common.model.response.SettingsResponse;
import bg.deck.common.model.response.StatsResponse;
import bg.deck.common.enums.Language;
import bg.deck.common.model.response.ReactionResponse;
import bg.deck.common.model.response.ChallengeAcceptedResponse;
import bg.deck.common.model.response.ChallengeView;
import bg.deck.common.model.response.FriendEvent;
import bg.deck.common.model.response.FriendRequestView;
import bg.deck.common.model.response.FriendView;
import bg.deck.common.model.response.FriendsResponse;
import bg.deck.common.model.response.FriendRanksResponse;
import bg.deck.common.model.response.GameRankView;
import bg.deck.common.model.response.FriendSearchResponse;
import bg.deck.common.model.response.FriendSearchHit;
import bg.deck.common.enums.FriendRelation;
import bg.deck.common.enums.FriendEventType;
import bg.deck.common.model.response.SearchGameResponse;
import bg.deck.common.model.request.ReactionRequest;
import bg.deck.common.model.request.AddFriendRequest;
import bg.deck.common.model.request.ChallengeRequest;
import bg.deck.common.enums.Reaction;
import bg.deck.tabla.model.response.TablaStateResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import bg.deck.common.model.response.TableInviteView;
import bg.deck.common.model.response.TableSeatView;
import bg.deck.common.enums.TableRole;
import bg.deck.common.enums.TableSeatStatus;

/**
 * The JSON the server sends and reads, pinned.
 *
 * <p>The client mirrors these shapes by hand, with no codegen, so any change
 * to a key — a renamed field, a dropped one, a boolean whose "is" prefix
 * Jackson decides to strip — breaks it silently. Every response is written
 * with every field set, and every request is read from the JSON the client
 * sends and validated empty; the result must match the snapshot committed
 * alongside this test. Refactoring a model class (to a record, say) is only
 * safe when this still passes.
 *
 * <p>To record a new snapshot after a deliberate change to the wire format:
 * {@code SNAPSHOT_WRITE=true ./mvnw test -Dtest=WireFormatSnapshotTest}.
 */
@DisplayName("The wire format")
class WireFormatSnapshotTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/wire-format-snapshot.json");

    private static final UUID ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private final JsonMapper json = JsonMapper.builder().build();

    private final Validator validator = Validation.byDefaultProvider()
            .configure()
            .messageInterpolator(new ParameterMessageInterpolator())
            .buildValidatorFactory()
            .getValidator();

    @Test
    @DisplayName("is exactly what it was")
    void matchesTheSnapshot() throws Exception {
        ObjectNode now = json.createObjectNode();
        responses().forEach((name, value) -> now.set(name, json.valueToTree(value)));
        requests().forEach((name, value) -> now.set(name, value));

        String written = json.writerWithDefaultPrettyPrinter().writeValueAsString(now);
        if ("true".equals(System.getenv("SNAPSHOT_WRITE"))) {
            Files.writeString(SNAPSHOT, written + System.lineSeparator(), StandardCharsets.UTF_8);
            return;
        }

        JsonNode expected = json.readTree(Files.readString(SNAPSHOT, StandardCharsets.UTF_8));
        // Compared as trees: key order is not part of the contract, keys are.
        assertEquals(expected, json.readTree(written),
                "the JSON on the wire changed — if that was meant, re-record the snapshot");
    }

    /* ---------------- what the server sends ---------------- */

    private Map<String, Object> responses() {
        Map<String, Object> out = new LinkedHashMap<>();

        out.put("AuthResponse", AuthResponse.builder()
                .status("SUCCESS").message("ok").token("access").refreshToken("refresh").username("Гост1234").build());

        out.put("ErrorResponse", ErrorResponse.builder()
                .timestamp(Instant.parse("2026-09-22T10:15:30Z")).status(400).error("Bad Request")
                .message("Невалиден ход.").details(Map.of("field", "reason")).path("/tabla/move").build());

        out.put("AvailableServicesResponse",
                new AvailableServicesResponse(List.of("SANTASE", "TABLA")));

        // Belot sends one of these per seat, each with that seat’s own hand.
        out.put("BelotProfileResponse", new BelotProfileResponse(31, 18, 13, "GOLD", 0));

        out.put("BelotStateResponse", new BelotStateResponse(
                ID,
                BelotGameStatus.PLAYING,
                null,
                BelotForfeit.INACTIVITY,
                "ivan",
                "0f5c1b6c9b4b4d2f8a1e6d3c2b7a9e8f0a1b2c3d4e5f60718293a4b5c6d7e8f9",
                List.of(new BelotSeatView(Seat.NORTH, Team.NORTH_SOUTH, "petko91", 5, 0, false, false),
                        new BelotSeatView(Seat.WEST, Team.EAST_WEST, "ninja2011", 5, 1, false, false),
                        new BelotSeatView(Seat.SOUTH, Team.NORTH_SOUTH, "gosho", 5, 0, false, false),
                        new BelotSeatView(Seat.EAST, Team.EAST_WEST, "ivan", 5, 3, true, false)),
                Seat.NORTH,
                3,
                Seat.WEST,
                BelotDealStatus.BIDDING,
                List.of(new Card(Suit.SPADES, Rank.ACE), new Card(Suit.HEARTS, Rank.JACK)),
                new BelotBiddingView(
                        Seat.SOUTH,
                        Contract.HEARTS,
                        Seat.NORTH,
                        Doubling.CONTRA,
                        List.of(new BelotBidView(Seat.NORTH, BidKind.BID, Contract.HEARTS),
                                new BelotBidView(Seat.WEST, BidKind.CONTRA, null)),
                        List.of(new BelotBidView(Seat.SOUTH, BidKind.PASS, null))),
                new BelotPlayView(
                        Contract.HEARTS,
                        Seat.NORTH,
                        Doubling.CONTRA,
                        Seat.EAST,
                        4,
                        List.of(new BelotPlayedCard(Seat.NORTH, new Card(Suit.CLUBS, Rank.TEN)),
                                new BelotPlayedCard(Seat.WEST, new Card(Suit.CLUBS, Rank.KING))),
                        null,
                        List.of(new Card(Suit.CLUBS, Rank.SEVEN)),
                        List.of(new BelotAnnouncement("TERZ/HEARTS/KING",
                                        List.of(new BelotDeclarationView(Seat.NORTH, DeclarationKind.TERZ,
                                                Suit.HEARTS, Rank.KING, 20))),
                                new BelotAnnouncement("NONE", List.of())),
                        List.of(new Card(Suit.HEARTS, Rank.KING))),
                new BelotTurnView(Seat.EAST, Instant.parse("2026-09-27T10:15:00Z"),
                        Instant.parse("2026-09-27T10:15:30Z")),
                new BelotDeclarationsView(
                        List.of(new BelotDeclarationView(Seat.NORTH, DeclarationKind.TERZ,
                                        Suit.SPADES, Rank.KING, 20),
                                new BelotDeclarationView(Seat.EAST, DeclarationKind.BELOTE,
                                        Suit.HEARTS, Rank.KING, 20)),
                        20, 20),
                List.of(new BelotDealRow(1, Contract.SPADES, Seat.NORTH, Team.NORTH_SOUTH,
                        Doubling.NONE, 97, 65, 20, 0, 10, 6, DealResult.MADE, null, 0, 0),
                        new BelotDealRow(2, Contract.NO_TRUMPS, Seat.EAST, Team.EAST_WEST,
                                Doubling.CONTRA, 120, 140, 0, 50, 0, 52, DealResult.INSIDE, null, 0, 0)),
                new BelotTrickView(2,
                        List.of(new BelotPlayedCard(Seat.EAST, new Card(Suit.HEARTS, Rank.ACE)),
                                new BelotPlayedCard(Seat.NORTH, new Card(Suit.HEARTS, Rank.SEVEN)),
                                new BelotPlayedCard(Seat.WEST, new Card(Suit.HEARTS, Rank.TEN)),
                                new BelotPlayedCard(Seat.SOUTH, new Card(Suit.HEARTS, Rank.KING))),
                        Seat.EAST),
                12,
                91, 64, 0, true, false, null));

        out.put("ReactionResponse", new ReactionResponse("petko91", Reaction.RED_CARD));
        ChallengeView challenge = new ChallengeView(ID, "petko91", "gosho", "SANTASE",
                Instant.parse("2026-11-21T19:30:00Z"));
        out.put("FriendsResponse", new FriendsResponse(
                List.of(new FriendView("gosho", true, "TABLA")),
                List.of(new FriendRequestView(ID, "ivan")),
                List.of(new FriendRequestView(ID, "ninja2011")),
                challenge, null,
                new TableInviteView(ID, "BELOT", "petko91",
                        List.of(new TableSeatView(TableRole.PARTNER, "gosho", TableSeatStatus.ACCEPTED),
                                new TableSeatView(TableRole.LEFT, "ivan", TableSeatStatus.INVITED),
                                new TableSeatView(TableRole.RIGHT, "maria", TableSeatStatus.DECLINED)),
                        Instant.parse("2026-11-21T19:33:00Z"))));
        out.put("FriendEvent", FriendEvent.about(FriendEventType.CHALLENGE, challenge, "petko91"));
        out.put("FriendEventStarted", FriendEvent.started("SANTASE", ID, "gosho"));
        out.put("ChallengeAcceptedResponse", new ChallengeAcceptedResponse("TABLA", ID));
        out.put("FriendRanksResponse", new FriendRanksResponse("gosho",
                List.of(new GameRankView("BELOT", "GOLD", 12),
                        new GameRankView("TABLA", "SILVER", 20))));
        out.put("FriendSearchResponse", new FriendSearchResponse(
                List.of(new FriendSearchHit("player1", FriendRelation.RECEIVED)), true));
        out.put("SearchGameResponse.waiting", SearchGameResponse.waiting());
        out.put("SearchGameResponse.started", SearchGameResponse.started(ID));

        CardDTO card = CardDTO.builder()
                .id(ID).suit("HEARTS").rank("ACE").points(11).isPlayable(true).isLastDrawn(true).build();
        out.put("CardDTO", card);

        out.put("GameStateResponse", GameStateResponse.builder()
                .gameId("g1").deck(List.of(card)).trumpCard(card).playedCard(card).opponentPlayedCard(card)
                .opponentPlayerCardsCount(6).remainingCardsCount(12)
                .firstPlayerUsername("petko91").firstPlayerResult(3)
                .secondPlayerUsername("ninja2011").secondPlayerResult(2)
                .firstPlayerTricks(4).secondPlayerTricks(1)
                .isOnTurn(true).isClosed(true)
                .winnerUsername("petko91").trickWinnerUsername("petko91").trickTakenBy("ninja2011").surrenderPlayerUsername("ninja2011")
                .trickFirstPlayerScore(66).trickSecondPlayerScore(40)
                .bonus(20).opponentPlayerBonus(40).inactivityCount(1).nextMoveTimeInSeconds(18)
                .opponentTurnStartedAt(Instant.parse("2026-09-27T10:15:00Z"))
                .opponentDeadline(Instant.parse("2026-09-27T10:15:33Z"))
                .build());

        HopDTO hop = new HopDTO(24, 18, 6, true, false, false);
        out.put("HopDTO", hop);
        ComboHopDTO combo = new ComboHopDTO(24, 13, List.of(18), List.of(6, 5));
        out.put("ComboHopDTO", combo);
        OpeningThrowDTO opening = new OpeningThrowDTO(5, 2);
        out.put("OpeningThrowDTO", opening);

        out.put("TablaStateResponse", TablaStateResponse.builder()
                .gameId("g1").gameType("TABLA").firstPlayerUsername("petko91").secondPlayerUsername("ninja2011")
                .mySide("WHITE").points(List.of(2, 0, -5)).myBar(1).opponentBar(2).myOff(3).opponentOff(4)
                .myPipCount(167).opponentPipCount(160).isOnTurn(true)
                .die1(5).die2(2).remainingDice(List.of(5, 2)).maxDiceUsable(2).usedDiceCount(0)
                .mustConfirm(true).noMovesAvailable(true)
                .legalHops(List.of(hop)).comboHops(List.of(combo)).pendingHops(List.of(hop))
                .winnerUsername("petko91").surrenderPlayerUsername("ninja2011").resultKind("GAMMON")
                .inactivityCount(1).nextMoveTimeInSeconds(40)
                .opponentTurnStartedAt(Instant.parse("2026-09-27T10:15:00Z"))
                .opponentDeadline(Instant.parse("2026-09-27T10:15:58Z"))
                .openingPhase(true).openingThrows(List.of(opening)).openingMine(5).openingOpponent(2)
                .serverSeedHash("abc").serverSeed("def")
                .build());

        GameStatsDTO stats = new GameStatsDTO(10, 4, "GOLD", 0);
        out.put("GameStatsDTO", stats);
        out.put("ProfileResponse", profile(stats));
        out.put("StatsResponse", new StatsResponse(Map.of("SANTASE", stats)));
        out.put("SettingsResponse", new SettingsResponse("ivan", "ivan@deck.bg", true, Language.EN));

        // The admin page.
        out.put("ServiceAvailability", new ServiceAvailability("BELOT", ServiceState.OFF, Scope.BETA));
        AdminPlayerRow account = new AdminPlayerRow("petko91", "petko@deck.bg", AccountRole.USER, Scope.BETA, true,
                Instant.parse("2026-01-05T09:00:00Z"), Instant.parse("2026-10-10T19:30:00Z"));
        out.put("AdminPlayerRow", account);
        out.put("AdminPlayerPage", new AdminPlayerPage(List.of(account), 0, 20, 1, 1));
        out.put("AdminPlayerDetail", new AdminPlayerDetail(account, List.of(new AdminGameDetail(
                "SANTASE",
                new AdminGameRecord(18, 13, 1611, "GOLD"),
                ID,
                List.of(new AdminGameRow(ID, Instant.parse("2026-09-27T10:15:00Z"), List.of("ninja2011"),
                        true, false))))));
        out.put("HealthResponse", new HealthResponse("UP"));
        out.put("MaintenanceResponse", new MaintenanceResponse(true));
        out.put("MaintenanceStatus", new MaintenanceStatus(true, Instant.parse("2026-12-12T21:00:00Z"), 3, 1,
                List.of(new MaintenanceGameCount("SANTASE", 3, 1))));

        return out;
    }

    private static ProfileResponse profile(GameStatsDTO stats) {
        return ProfileResponse.builder()
                .santaseWins(10)
                .santaseLosses(4)
                .rank("GOLD")
                .emailConfirmed(true)
                .stats(Map.of("SANTASE", stats))
                .role("USER")
                .language(Language.EN)
                .build();
    }

    /* ---------------- what the server reads ---------------- */

    /**
     * Each request as the client sends it, read and written back — which shows
     * the fields the server actually takes in — and the constraints an empty
     * body breaks, which shows the validation is still attached.
     */
    private Map<String, JsonNode> requests() {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        read(out, AdminMaintenanceRequest.class, "{\"stopped\":true}");
        read(out, AdminScopeRequest.class, "{\"scope\":\"BETA\"}");
        read(out, AdminServiceRequest.class, "{\"state\":\"OFF\",\"requiredScope\":\"BETA\"}");
        read(out, CardRequest.class, "{\"cardId\":\"" + ID + "\"}");
        read(out, ChangeForgottenPasswordRequest.class, "{\"newPassword\":\"secret12\",\"token\":\"" + ID + "\"}");
        read(out, ChangePasswordRequest.class, "{\"currentPassword\":\"secret12\",\"newPassword\":\"secret34\"}");
        read(out, ConfirmDeletionRequest.class, "{\"token\":\"" + ID + "\"}");
        read(out, ForgotPasswordEmailRequest.class, "{\"email\":\"petko@example.com\"}");
        read(out, LoginRequest.class, "{\"username\":\"petko91\",\"password\":\"secret12\"}");
        read(out, MoveRequest.class, "{\"from\":24,\"die\":6}");
        read(out, RefreshRequest.class, "{\"refreshToken\":\"refresh\"}");
        read(out, RegisterRequest.class, "{\"username\":\"petko91\",\"password\":\"secret12\",\"email\":\"petko@example.com\",\"language\":\"en\"}");
        read(out, LanguageRequest.class, "{\"language\":\"en\"}");
        read(out, GuestRequest.class, "{\"language\":\"en\"}");
        read(out, UserDeletionRequest.class, "{\"password\":\"secret12\"}");
        read(out, BelotBidRequest.class, "{\"kind\":\"BID\",\"contract\":\"ALL_TRUMPS\"}");
        read(out, BelotPlayRequest.class,
                "{\"card\":{\"suit\":\"SPADES\",\"rank\":\"ACE\"},\"announce\":\"NONE\",\"belote\":false}");
        read(out, BelotCutRequest.class, "{\"at\":12}");
        read(out, ReactionRequest.class, "{\"reaction\":\"LAUGH\"}");
        read(out, AddFriendRequest.class, "{\"username\":\"gosho\"}");
        read(out, ChallengeRequest.class, "{\"username\":\"gosho\",\"game\":\"SANTASE\"}");

        return out;
    }

    private void read(Map<String, JsonNode> out, Class<?> type, String body) {
        ObjectNode node = json.createObjectNode();
        Object full = json.readValue(body, type);
        node.set("readsBack", json.valueToTree(full));
        node.put("violationsWhenFull", violations(full).toString());
        node.put("violationsWhenEmpty", violations(json.readValue("{}", type)).toString());
        out.put(type.getSimpleName(), node);
    }

    private Set<String> violations(Object value) {
        Set<String> out = new TreeSet<>();
        for (ConstraintViolation<Object> v : validator.validate(value)) {
            out.add(v.getPropertyPath() + ":" + v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName());
        }
        return out;
    }
}
