package bg.deck.common.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Wrong passwords, counted by account")
class LoginAttemptServiceTest {

    private final LoginAttemptService attempts = new LoginAttemptService();

    @Test
    @DisplayName("locks after the allowed number of wrong passwords, in any case of the name, and not before")
    void locksAfterTooMany() {
        for (int i = 0; i < LoginAttemptService.MAX_FAILURES - 1; i++) {
            attempts.failed("Petko91");
        }
        assertThat(attempts.isLocked("petko91")).isFalse();

        attempts.failed("PETKO91");
        assertThat(attempts.isLocked("petko91")).isTrue();
        assertThat(attempts.isLocked("someoneelse")).isFalse();
    }

    @Test
    @DisplayName("the right password starts the count over")
    void successClears() {
        for (int i = 0; i < LoginAttemptService.MAX_FAILURES; i++) {
            attempts.failed("petko91");
        }
        attempts.succeeded("petko91");
        assertThat(attempts.isLocked("petko91")).isFalse();
    }
}
