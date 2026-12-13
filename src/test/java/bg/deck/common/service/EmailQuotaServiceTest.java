package bg.deck.common.service;

import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.exception.EmailLimitException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Emails to one address")
class EmailQuotaServiceTest {

    private static final Instant START = Instant.parse("2026-12-13T10:00:00Z");

    private Clock clock;
    private EmailQuotaService quota;

    @BeforeEach
    void setUp() {
        clock = mock(Clock.class);
        at(START);
        quota = new EmailQuotaService(clock);
    }

    private void at(Instant now) {
        when(clock.instant()).thenReturn(now);
    }

    @Test
    @DisplayName("three go, the fourth is refused with the time the first falls out")
    void threeThenRefused() {
        quota.take("petko@deck.bg");
        at(START.plus(Duration.ofHours(1)));
        quota.take("petko@deck.bg");
        at(START.plus(Duration.ofHours(2)));
        quota.take("petko@deck.bg");

        at(START.plus(Duration.ofHours(3)));
        EmailLimitException refused = assertThrows(EmailLimitException.class, () -> quota.take("petko@deck.bg"));
        assertThat(refused.getMessage()).isEqualTo(ExceptionConstants.EMAIL_LIMIT);
        assertThat(refused.getAvailableAt()).isEqualTo(START.plus(EmailQuotaService.WINDOW));
        assertThat(quota.tryTake("petko@deck.bg")).isFalse();
    }

    @Test
    @DisplayName("a second within a minute is refused until the minute is up")
    void aMinuteBetween() {
        quota.take("petko@deck.bg");
        at(START.plusSeconds(20));

        EmailLimitException refused = assertThrows(EmailLimitException.class, () -> quota.take("petko@deck.bg"));
        assertThat(refused.getMessage()).isEqualTo(ExceptionConstants.EMAIL_TOO_SOON);
        assertThat(refused.getAvailableAt()).isEqualTo(START.plus(EmailQuotaService.GAP));

        at(START.plus(EmailQuotaService.GAP));
        assertThat(quota.tryTake("petko@deck.bg")).isTrue();
    }

    @Test
    @DisplayName("the same address in other letters is the same address")
    void caseDoesNotMatter() {
        quota.take("Petko@Deck.bg");
        at(START.plusSeconds(20));

        assertThat(quota.tryTake("petko@deck.bg ")).isFalse();
        assertThat(quota.tryTake("other@deck.bg")).isTrue();
    }

    @Test
    @DisplayName("once a day has passed since the first, one more may go")
    void windowRolls() {
        quota.take("petko@deck.bg");
        at(START.plus(Duration.ofHours(5)));
        quota.take("petko@deck.bg");
        at(START.plus(Duration.ofHours(6)));
        quota.take("petko@deck.bg");

        at(START.plus(EmailQuotaService.WINDOW).plusSeconds(1));
        assertThat(quota.tryTake("petko@deck.bg")).isTrue();
        at(START.plus(EmailQuotaService.WINDOW).plus(Duration.ofMinutes(2)));
        assertThat(quota.tryTake("petko@deck.bg")).isFalse();
    }
}
