package bg.deck.belot.service;

import bg.deck.belot.enums.Seat;
import bg.deck.common.model.dto.TableLineup;
import bg.deck.common.service.TableStarter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Belot's side of a table gathered among friends: the one who gathered it sits
 * south, their partner north, and the two opponents west and east — on their
 * left and right as the table is drawn for them.
 */
@RequiredArgsConstructor
@Component
public class BelotTableStarter implements TableStarter {

    private final BelotService belotService;

    @Override
    public String code() {
        return BelotService.BELOT;
    }

    @Override
    public UUID startFriendly(TableLineup lineup) {
        Map<Seat, String> players = new EnumMap<>(Seat.class);
        players.put(Seat.SOUTH, lineup.host());
        players.put(Seat.NORTH, lineup.partner());
        players.put(Seat.WEST, lineup.left());
        players.put(Seat.EAST, lineup.right());
        return belotService.startFriendly(players);
    }
}
