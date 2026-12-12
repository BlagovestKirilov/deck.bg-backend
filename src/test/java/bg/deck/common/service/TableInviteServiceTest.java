package bg.deck.common.service;

import bg.deck.common.repository.MaintenanceStopRepository;
import bg.deck.common.enums.FriendEventType;
import bg.deck.common.enums.TableRole;
import bg.deck.common.enums.TableSeatStatus;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.exception.NotFoundException;
import bg.deck.common.model.dto.TableLineup;
import bg.deck.common.model.response.FriendEvent;
import bg.deck.common.model.response.TableInviteView;
import bg.deck.common.model.response.TableSeatView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Tables of four gathered among friends")
class TableInviteServiceTest {

    private static final UUID GAME_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    private final FriendshipService friendships = mock(FriendshipService.class);
    private final PresenceService presence = mock(PresenceService.class);
    private final AvailabilityService availability = mock(AvailabilityService.class);
    private final WebSocketService socket = mock(WebSocketService.class);
    private final ChallengeService challenges = mock(ChallengeService.class);
    private final TableStarter belot = mock(TableStarter.class);

    private TableInviteService tables;

    @BeforeEach
    void setUp() {
        when(belot.code()).thenReturn("BELOT");
        when(belot.startFriendly(any())).thenReturn(GAME_ID);
        when(friendships.areFriends(eq("host"), anyString())).thenReturn(true);
        when(friendships.areFriends("host", "stranger")).thenReturn(false);
        when(presence.isOnline(any())).thenReturn(true);
        when(presence.playing(any())).thenReturn(Optional.empty());
        tables = new TableInviteService(friendships, presence, availability, new MaintenanceGate(mock(MaintenanceStopRepository.class)), socket, challenges,
                List.of(belot));
    }

    private TableInviteView gather() {
        return tables.invite("host", "belot", "partner", "lefty", "righty");
    }

    @Test
    @DisplayName("an invitation reaches the three friends, each to their own seat")
    void theThreeAreAsked() {
        TableInviteView table = gather();

        assertThat(table.game()).isEqualTo("BELOT");
        assertThat(table.seats()).extracting(TableSeatView::role, TableSeatView::username, TableSeatView::status)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(TableRole.PARTNER, "partner", TableSeatStatus.INVITED),
                        org.assertj.core.groups.Tuple.tuple(TableRole.LEFT, "lefty", TableSeatStatus.INVITED),
                        org.assertj.core.groups.Tuple.tuple(TableRole.RIGHT, "righty", TableSeatStatus.INVITED));
        for (String name : List.of("partner", "lefty", "righty")) {
            assertThat(lastSentTo(name).type()).isEqualTo(FriendEventType.TABLE_INVITE);
            assertThat(tables.tableOf(name)).contains(table);
        }
        assertThat(tables.tableOf("host")).contains(table);
    }

    @Test
    @DisplayName("only three different friends who are here and free can be asked")
    void refusals() {
        assertThrows(BadRequestException.class, () -> tables.invite("host", "BELOT", "partner", "partner", "righty"));
        assertThrows(BadRequestException.class, () -> tables.invite("host", "BELOT", "host", "lefty", "righty"));
        assertThrows(BadRequestException.class, () -> tables.invite("host", "BELOT", "stranger", "lefty", "righty"));
        assertThrows(BadRequestException.class, () -> tables.invite("host", "CHESS", "partner", "lefty", "righty"));

        when(presence.isOnline("lefty")).thenReturn(false);
        assertThrows(BadRequestException.class, this::gather);
        when(presence.isOnline("lefty")).thenReturn(true);

        when(presence.playing("righty")).thenReturn(Optional.of("TABLA"));
        assertThrows(BadRequestException.class, this::gather);
        when(presence.playing("righty")).thenReturn(Optional.empty());

        when(challenges.involves("partner")).thenReturn(true);
        assertThrows(BadRequestException.class, this::gather);
        when(challenges.involves("partner")).thenReturn(false);

        gather();
        // One table at a time, for the gatherer and for each of the three.
        assertThrows(BadRequestException.class, this::gather);
    }

    @Test
    @DisplayName("the last of the three to say yes starts the game for all four")
    void allThreeAcceptAndItStarts() {
        TableInviteView table = gather();

        tables.accept("partner", table.id());
        tables.accept("lefty", table.id());
        verify(belot, never()).startFriendly(any());
        assertThat(lastSentTo("host").type()).isEqualTo(FriendEventType.TABLE_UPDATED);

        tables.accept("righty", table.id());

        verify(belot).startFriendly(new TableLineup("host", "partner", "lefty", "righty"));
        for (String name : List.of("host", "partner", "lefty", "righty")) {
            FriendEvent started = lastSentTo(name);
            assertThat(started.type()).isEqualTo(FriendEventType.GAME_STARTED);
            assertThat(started.gameId()).isEqualTo(GAME_ID);
        }
        assertThat(tables.tableOf("host")).isEmpty();
    }

    @Test
    @DisplayName("a seat turned down can be given to another friend, a taken one cannot")
    void declineAndReplace() {
        TableInviteView table = gather();
        tables.accept("partner", table.id());

        tables.decline("lefty", table.id());

        assertThat(lastSentTo("host").type()).isEqualTo(FriendEventType.TABLE_DECLINED);
        assertThat(lastSentTo("host").from()).isEqualTo("lefty");
        assertThat(tables.tableOf("lefty")).isEmpty();

        tables.replace("host", table.id(), TableRole.LEFT, "newcomer");

        TableInviteView now = tables.tableOf("host").orElseThrow();
        assertThat(now.seats()).contains(new TableSeatView(TableRole.LEFT, "newcomer", TableSeatStatus.INVITED));
        assertThat(lastSentTo("newcomer").type()).isEqualTo(FriendEventType.TABLE_INVITE);
        assertThat(now.expiresAt()).isAfterOrEqualTo(table.expiresAt());

        assertThrows(BadRequestException.class,
                () -> tables.replace("host", table.id(), TableRole.PARTNER, "someone"));
        assertThrows(BadRequestException.class,
                () -> tables.replace("partner", table.id(), TableRole.RIGHT, "someone"));
    }

    @Test
    @DisplayName("the friend replaced before answering is told their invitation is over")
    void theReplacedFriendIsTold() {
        TableInviteView table = gather();

        tables.replace("host", table.id(), TableRole.RIGHT, "newcomer");

        assertThat(lastSentTo("righty").type()).isEqualTo(FriendEventType.TABLE_CANCELLED);
        assertThat(tables.tableOf("righty")).isEmpty();
    }

    @Test
    @DisplayName("the gatherer can give the table up, and everyone asked is told")
    void cancel() {
        TableInviteView table = gather();

        tables.cancel("host", table.id());

        for (String name : List.of("partner", "lefty", "righty")) {
            assertThat(lastSentTo(name).type()).isEqualTo(FriendEventType.TABLE_CANCELLED);
        }
        assertThat(tables.tableOf("host")).isEmpty();
        assertThrows(NotFoundException.class, () -> tables.accept("partner", table.id()));
    }

    @Test
    @DisplayName("runs out after its time, but not on a deadline it was given again")
    void expiry() {
        TableInviteView table = gather();
        clearInvocations(socket);

        tables.expire(table.id(), Instant.EPOCH);
        assertThat(tables.tableOf("host")).isPresent();

        tables.expire(table.id(), table.expiresAt());
        assertThat(tables.tableOf("host")).isEmpty();
        assertThat(lastSentTo("partner").type()).isEqualTo(FriendEventType.TABLE_EXPIRED);
    }

    @Test
    @DisplayName("a game that cannot start leaves nobody waiting")
    void aFailedStartCancels() {
        when(belot.startFriendly(any())).thenThrow(new BadRequestException("busy"));
        TableInviteView table = gather();
        tables.accept("partner", table.id());
        tables.accept("lefty", table.id());

        assertThrows(BadRequestException.class, () -> tables.accept("righty", table.id()));

        assertThat(lastSentTo("host").type()).isEqualTo(FriendEventType.TABLE_CANCELLED);
        assertThat(tables.tableOf("host")).isEmpty();
    }

    private FriendEvent lastSentTo(String username) {
        ArgumentCaptor<FriendEvent> event = ArgumentCaptor.forClass(FriendEvent.class);
        verify(socket, atLeastOnce()).notifyFriends(eq(username), event.capture());
        return event.getAllValues().getLast();
    }
}
