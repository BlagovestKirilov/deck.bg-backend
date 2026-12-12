package bg.deck.common.service;

import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.enums.FriendEventType;
import bg.deck.common.enums.TableRole;
import bg.deck.common.enums.TableSeatStatus;
import bg.deck.common.exception.BadRequestException;
import bg.deck.common.exception.NotFoundException;
import bg.deck.common.model.dto.TableLineup;
import bg.deck.common.model.event.UserDeleted;
import bg.deck.common.model.response.FriendEvent;
import bg.deck.common.model.response.TableInviteView;
import bg.deck.common.model.response.TableSeatView;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Tables of four gathered among friends: one friend asks three others to the
 * seats around them — a partner across the table, an opponent on each side —
 * and the game starts once all three have said yes. A game that counts for
 * none of them.
 *
 * <p>The four-player counterpart of {@link ChallengeService}, and kept in
 * memory the same way: a table waits {@link #TIME_TO_GATHER} for its last
 * seat, and one lost to a restart is simply gathered again. A player is in
 * at most one invitation of either kind at a time, so a screen never has two
 * to answer.
 *
 * <p>Every change is made under the one lock of this service: a table is
 * read, changed and put back whole, and there are few enough of them that
 * nobody waits on it.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class TableInviteService {

    /** How long a table waits for its last seat; given again whenever the gatherer changes a seat. */
    static final Duration TIME_TO_GATHER = Duration.ofMinutes(3);

    private final FriendshipService friendshipService;
    private final PresenceService presenceService;
    private final AvailabilityService availabilityService;
    private final MaintenanceGate maintenanceGate;
    private final WebSocketService webSocketService;
    private final ChallengeService challengeService;
    private final List<TableStarter> starters;

    private final Map<UUID, TableInviteView> open = new ConcurrentHashMap<>();

    /** Gathers a table: asks three friends to the seats around this player, and tells each. */
    public synchronized TableInviteView invite(String host, String game, String partner, String left, String right) {
        String code = game.trim().toUpperCase();
        starterFor(code);
        Map<TableRole, String> chosen = new EnumMap<>(TableRole.class);
        chosen.put(TableRole.PARTNER, partner.trim());
        chosen.put(TableRole.LEFT, left.trim());
        chosen.put(TableRole.RIGHT, right.trim());
        Set<String> everyone = new HashSet<>(chosen.values());
        everyone.add(host);
        if (everyone.size() != 4) {
            throw new BadRequestException(ExceptionConstants.TABLE_SEATS_DISTINCT);
        }
        availabilityService.requireAvailable(code, host);
        if (presenceService.playing(host).isPresent()) {
            throw new BadRequestException(ExceptionConstants.CHALLENGE_YOU_ARE_PLAYING);
        }
        if (involves(host) || challengeService.involves(host)) {
            throw new BadRequestException(ExceptionConstants.CHALLENGE_ALREADY_OPEN);
        }
        chosen.values().forEach(name -> requireInvitable(host, name, code));

        List<TableSeatView> seats = chosen.entrySet().stream()
                .map(entry -> new TableSeatView(entry.getKey(), entry.getValue(), TableSeatStatus.INVITED))
                .toList();
        TableInviteView table = new TableInviteView(UUID.randomUUID(), code, host, seats,
                Instant.now().plus(TIME_TO_GATHER));
        open.put(table.id(), table);
        log.info("{} is gathering a {} table: {}", host, code, chosen);
        chosen.values().forEach(name -> tell(name, FriendEventType.TABLE_INVITE, host));
        expireLater(table);
        return table;
    }

    /** Takes the seat this player was asked to; the last one to do so starts the game. */
    public synchronized void accept(String me, UUID id) {
        // Before the seat is taken: the table stays as it was, to be finished
        // once games may start again.
        maintenanceGate.requireOpen();
        TableInviteView table = require(id);
        TableSeatView seat = seatOf(table, me)
                .filter(taken -> taken.status() == TableSeatStatus.INVITED)
                .orElseThrow(() -> new NotFoundException(ExceptionConstants.TABLE_GONE));
        TableInviteView now = withSeat(table, new TableSeatView(seat.role(), me, TableSeatStatus.ACCEPTED),
                table.expiresAt());
        if (now.seats().stream().allMatch(taken -> taken.status() == TableSeatStatus.ACCEPTED)) {
            start(now, me);
            return;
        }
        open.put(id, now);
        tellAllBut(now, me, FriendEventType.TABLE_UPDATED);
    }

    /**
     * Turns down a seat — or gets up from one taken earlier. The gatherer is
     * told, and may give it to another friend. The gatherer giving up their own
     * table is {@link #cancel}.
     */
    public synchronized void decline(String me, UUID id) {
        TableInviteView table = require(id);
        if (table.host().equals(me)) {
            cancel(me, id);
            return;
        }
        TableSeatView seat = seatOf(table, me)
                .filter(taken -> taken.status() != TableSeatStatus.DECLINED)
                .orElseThrow(() -> new NotFoundException(ExceptionConstants.TABLE_GONE));
        TableInviteView now = withSeat(table, new TableSeatView(seat.role(), me, TableSeatStatus.DECLINED),
                table.expiresAt());
        open.put(id, now);
        tell(table.host(), FriendEventType.TABLE_DECLINED, me);
        tellAllBut(now, table.host(), FriendEventType.TABLE_UPDATED);
    }

    /**
     * Gives a seat nobody has taken — still waiting, or turned down — to
     * another friend. Only the gatherer may, and the table waits its full
     * time again from now.
     */
    public synchronized void replace(String me, UUID id, TableRole role, String username) {
        TableInviteView table = require(id);
        if (!table.host().equals(me)) {
            throw new BadRequestException(ExceptionConstants.TABLE_NOT_HOST);
        }
        TableSeatView seat = table.seats().stream().filter(taken -> taken.role() == role).findFirst()
                .orElseThrow(() -> new NotFoundException(ExceptionConstants.TABLE_GONE));
        if (seat.status() == TableSeatStatus.ACCEPTED) {
            throw new BadRequestException(ExceptionConstants.TABLE_SEAT_TAKEN);
        }
        String name = username.trim();
        boolean elsewhere = name.equals(table.host()) || table.seats().stream()
                .anyMatch(taken -> taken.role() != role && taken.username().equals(name));
        if (elsewhere) {
            throw new BadRequestException(ExceptionConstants.TABLE_SEATS_DISTINCT);
        }
        if (!name.equals(seat.username()) || seat.status() == TableSeatStatus.DECLINED) {
            requireInvitable(me, name, table.game());
        }

        TableInviteView now = withSeat(table, new TableSeatView(role, name, TableSeatStatus.INVITED),
                Instant.now().plus(TIME_TO_GATHER));
        open.put(id, now);
        if (!name.equals(seat.username()) && seat.status() == TableSeatStatus.INVITED) {
            // The friend who had not answered yet: their invitation is over.
            tell(seat.username(), FriendEventType.TABLE_CANCELLED, me);
        }
        tell(name, FriendEventType.TABLE_INVITE, me);
        tellAllBut(now, name, FriendEventType.TABLE_UPDATED);
        expireLater(now);
    }

    /** Gives up the table this player is gathering; everyone asked to it is told. */
    public synchronized void cancel(String me, UUID id) {
        TableInviteView table = require(id);
        if (!table.host().equals(me)) {
            decline(me, id);
            return;
        }
        open.remove(id);
        log.info("{} gave up their {} table", me, table.game());
        tellAllBut(table, me, FriendEventType.TABLE_CANCELLED);
    }

    /** The table this player is gathering, or is still asked to, if any. */
    public Optional<TableInviteView> tableOf(String username) {
        return open.values().stream().filter(table -> isAt(table, username)).findFirst();
    }

    /** True while this player gathers a table, or is asked to one they have not turned down. */
    public boolean involves(String username) {
        return tableOf(username).isPresent();
    }

    /** Lets a deleted account go: a table they gathered is given up, a seat they held is turned down. */
    @EventListener
    public void onUserDeleted(UserDeleted event) {
        tableOf(event.username()).ifPresent(table -> {
            if (table.host().equals(event.username())) {
                cancel(event.username(), table.id());
            } else {
                decline(event.username(), table.id());
            }
        });
    }

    synchronized void expire(UUID id, Instant at) {
        TableInviteView table = open.get(id);
        // Gone already, or given more time since this was set.
        if (table == null || !table.expiresAt().equals(at)) {
            return;
        }
        open.remove(id);
        log.info("{}'s {} table ran out of time", table.host(), table.game());
        everyone(table).forEach(name -> tell(name, FriendEventType.TABLE_EXPIRED, table.host()));
    }

    private void start(TableInviteView table, String me) {
        open.remove(table.id());
        TableLineup lineup = new TableLineup(table.host(), usernameAt(table, TableRole.PARTNER),
                usernameAt(table, TableRole.LEFT), usernameAt(table, TableRole.RIGHT));
        try {
            UUID gameId = starterFor(table.game()).startFriendly(lineup);
            log.info("{}'s {} table is full: game {}", table.host(), table.game(), gameId);
            FriendEvent started = FriendEvent.started(table.game(), gameId, me);
            everyone(table).forEach(name -> webSocketService.notifyFriends(name, started));
        } catch (RuntimeException e) {
            // One of them sat down somewhere else in the meantime. Nobody is
            // left waiting at a table that will not start.
            everyone(table).forEach(name -> tell(name, FriendEventType.TABLE_CANCELLED, me));
            throw e;
        }
    }

    private void requireInvitable(String host, String name, String code) {
        if (!friendshipService.areFriends(host, name)) {
            throw new BadRequestException(ExceptionConstants.CHALLENGE_NOT_FRIENDS);
        }
        availabilityService.requireAvailable(code, name);
        if (!presenceService.isOnline(name)) {
            throw new BadRequestException(String.format(ExceptionConstants.CHALLENGE_OFFLINE, name));
        }
        if (presenceService.playing(name).isPresent()) {
            throw new BadRequestException(String.format(ExceptionConstants.CHALLENGE_BUSY, name));
        }
        if (involves(name) || challengeService.involves(name)) {
            throw new BadRequestException(String.format(ExceptionConstants.TABLE_PLAYER_INVITED, name));
        }
    }

    private void expireLater(TableInviteView table) {
        long wait = Math.max(0, Duration.between(Instant.now(), table.expiresAt()).toMillis());
        CompletableFuture.delayedExecutor(wait, TimeUnit.MILLISECONDS)
                .execute(() -> expire(table.id(), table.expiresAt()));
    }

    private TableInviteView require(UUID id) {
        TableInviteView table = open.get(id);
        if (table == null) {
            throw new NotFoundException(ExceptionConstants.TABLE_GONE);
        }
        return table;
    }

    private static TableInviteView withSeat(TableInviteView table, TableSeatView seat, Instant expiresAt) {
        List<TableSeatView> seats = new ArrayList<>(table.seats());
        seats.replaceAll(taken -> taken.role() == seat.role() ? seat : taken);
        return new TableInviteView(table.id(), table.game(), table.host(), List.copyOf(seats), expiresAt);
    }

    private static Optional<TableSeatView> seatOf(TableInviteView table, String username) {
        return table.seats().stream().filter(seat -> seat.username().equals(username)).findFirst();
    }

    private static String usernameAt(TableInviteView table, TableRole role) {
        return table.seats().stream().filter(seat -> seat.role() == role)
                .map(TableSeatView::username).findFirst().orElseThrow();
    }

    /** The gatherer and the friends still asked; whoever turned their seat down is no longer at it. */
    private static List<String> everyone(TableInviteView table) {
        List<String> names = new ArrayList<>();
        names.add(table.host());
        table.seats().stream()
                .filter(seat -> seat.status() != TableSeatStatus.DECLINED)
                .forEach(seat -> names.add(seat.username()));
        return names;
    }

    private static boolean isAt(TableInviteView table, String username) {
        return table.host().equals(username) || table.seats().stream()
                .anyMatch(seat -> seat.username().equals(username) && seat.status() != TableSeatStatus.DECLINED);
    }

    private void tellAllBut(TableInviteView table, String skip, FriendEventType type) {
        everyone(table).stream().filter(name -> !name.equals(skip))
                .forEach(name -> tell(name, type, table.host()));
    }

    private void tell(String username, FriendEventType type, String from) {
        webSocketService.notifyFriends(username, FriendEvent.of(type, from));
    }

    private TableStarter starterFor(String code) {
        return starters.stream()
                .filter(starter -> starter.code().equals(code))
                .findFirst()
                .orElseThrow(() -> new BadRequestException(ExceptionConstants.CHALLENGE_GAME_UNKNOWN));
    }
}
