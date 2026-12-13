package bg.deck.common.service;

import bg.deck.common.constant.Constants;
import bg.deck.common.enums.Language;
import bg.deck.common.model.Guest;
import bg.deck.common.repository.GuestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;

/**
 * Guests: visitors playing the computer without an account. The only place
 * {@link GuestRepository} is spoken to.
 *
 * <p>Depends on nothing else, so {@link JwtService} and the games' seat
 * services can ask it whether a name is a guest without closing a circle.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class GuestService {

    /** Four digits while they last, then more: a clash only means another draw. */
    private static final int ATTEMPTS_PER_LENGTH = 20;

    private final GuestRepository guestRepository;
    private final SecureRandom random = new SecureRandom();

    /** A new guest under a name nobody has, {@code Гост} and digits. */
    @Transactional
    public Guest create(Language language) {
        for (int digits = 4; digits <= 8; digits++) {
            int low = (int) Math.pow(10, digits - 1);
            for (int attempt = 0; attempt < ATTEMPTS_PER_LENGTH; attempt++) {
                String name = Constants.GUEST_PREFIX + (low + random.nextInt(9 * low));
                if (!guestRepository.existsByUsername(name)) {
                    Guest guest = guestRepository.save(new Guest(name, language));
                    log.info("Guest {} started", name);
                    return guest;
                }
            }
        }
        throw new IllegalStateException("No free guest name");
    }

    /** True for a guest's name - never for a person's, which is Latin. */
    @Transactional(readOnly = true)
    public boolean exists(String username) {
        return isGuestName(username) && guestRepository.existsByUsername(username);
    }

    /** A token refresh: the guest is still here. */
    @Transactional
    public void markSeen(String username) {
        guestRepository.findByUsername(username).ifPresent(guest -> {
            guest.seen(Instant.now());
            guestRepository.save(guest);
        });
    }

    /** Whether this name is one a guest would have, without asking the table. */
    public static boolean isGuestName(String username) {
        return username != null && username.startsWith(Constants.GUEST_PREFIX);
    }
}
