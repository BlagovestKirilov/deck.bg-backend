package bg.deck.common.controller;

import bg.deck.common.exception.MaintenanceException;
import bg.deck.common.model.request.ForgotPasswordEmailRequest;
import bg.deck.common.model.request.LoginRequest;
import bg.deck.common.model.request.RefreshRequest;
import bg.deck.common.model.request.RegisterRequest;
import bg.deck.common.model.response.AuthResponse;
import bg.deck.common.service.AuthService;
import bg.deck.common.service.MaintenanceGate;
import bg.deck.common.service.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Accounts while the site is closed for an update")
class AuthControllerMaintenanceTest {

    private final AuthService authService = mock(AuthService.class);
    private final MaintenanceGate gate = mock(MaintenanceGate.class);
    private final UserAccountService accounts = mock(UserAccountService.class);
    private final AuthController controller = new AuthController(authService, gate, accounts);
    private final HttpServletRequest request = mock(HttpServletRequest.class);

    private void closed() {
        when(gate.isClosed()).thenReturn(true);
        org.mockito.Mockito.doThrow(new MaintenanceException("closed")).when(gate).requireOpenForAccounts();
    }

    @Test
    @DisplayName("a player cannot sign in, register or ask for a new password")
    void playersAreKeptOut() {
        closed();
        when(authService.login(any(), any())).thenReturn(AuthResponse.builder().token("t").build());

        assertThrows(MaintenanceException.class,
                () -> controller.login(new LoginRequest("petko91", "secret12"), request));
        assertThrows(MaintenanceException.class,
                () -> controller.register(new RegisterRequest("petko91", "secret12", "p@deck.bg")));
        assertThrows(MaintenanceException.class,
                () -> controller.forgotPassword(new ForgotPasswordEmailRequest("p@deck.bg")));
        verify(authService, never()).register(any());
        verify(authService, never()).forgotPassword(any());
    }

    @Test
    @DisplayName("an admin still signs in, to open the site again")
    void anAdminGetsIn() {
        closed();
        when(accounts.isAdmin("boss")).thenReturn(true);
        when(authService.login(any(), any())).thenReturn(AuthResponse.builder().token("t").build());

        assertThat(controller.login(new LoginRequest("boss", "secret12"), request).getBody().token()).isEqualTo("t");
    }

    @Test
    @DisplayName("a player in a game stays signed in: a token refresh is never refused")
    void refreshIsNeverRefused() {
        closed();
        when(authService.refreshToken("r")).thenReturn(AuthResponse.builder().token("t2").build());

        assertThat(controller.refresh(new RefreshRequest("r")).getBody().token()).isEqualTo("t2");
    }
}
