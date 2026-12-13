package bg.deck.common.controller;

import bg.deck.common.model.request.ChangeForgottenPasswordRequest;
import bg.deck.common.model.request.ForgotPasswordEmailRequest;
import bg.deck.common.model.request.GuestRequest;
import bg.deck.common.model.request.LoginRequest;
import bg.deck.common.model.request.RefreshRequest;
import bg.deck.common.model.request.RegisterRequest;
import bg.deck.common.model.response.AuthResponse;
import bg.deck.common.service.AuthService;
import bg.deck.common.service.MaintenanceGate;
import bg.deck.common.service.UserAccountService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

import static bg.deck.common.constant.Constants.DECK_BG;
import static bg.deck.common.constant.Constants.DECK_BG_INVALID_LINK;
import static bg.deck.common.constant.Constants.DECK_BG_SUCCESS_CONFIRMATION;
import static bg.deck.common.constant.Constants.TOKEN;

@RequiredArgsConstructor
@RequestMapping("/auth")
@RestController
public class AuthController {

    private final AuthService authService;
    private final MaintenanceGate maintenanceGate;
    private final UserAccountService userAccountService;

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest loginRequest, HttpServletRequest request) {
        AuthResponse signedIn = authService.login(loginRequest, request);
        // While the site is closed for an update only an admin gets in - the
        // one who has to open it again. Asked once the password is right, so
        // a wrong one is answered as always and nobody learns who is an admin.
        if (maintenanceGate.isClosed() && !userAccountService.isAdmin(loginRequest.username())) {
            maintenanceGate.requireOpenForAccounts();
        }
        return ResponseEntity.ok(signedIn);
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest registerRequest) {
        maintenanceGate.requireOpenForAccounts();
        return ResponseEntity.ok(authService.register(registerRequest));
    }

    /**
     * Play as a guest: the computer only, no account. Closed with the site, as
     * registering is - a guest could start no game then anyway.
     */
    @PostMapping("/guest")
    public ResponseEntity<AuthResponse> guest(@RequestBody(required = false) GuestRequest request) {
        maintenanceGate.requireOpenForAccounts();
        return ResponseEntity.ok(authService.guest(request == null ? null : request.language()));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refreshToken(request.refreshToken()));
    }

    @GetMapping("/confirm-email")
    public ResponseEntity<Void> confirmEmail(@RequestParam(TOKEN) UUID confirmationToken) {
        // Closed for an update: to the site, which says so. The link is not
        // used up, so it works once the site is open again.
        if (maintenanceGate.isClosed()) {
            return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(DECK_BG)).build();
        }

        boolean confirmed = authService.confirmEmail(confirmationToken);

        String redirectUrl = confirmed ? DECK_BG_SUCCESS_CONFIRMATION : DECK_BG_INVALID_LINK;

        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(redirectUrl))
                .build();
    }

    @GetMapping("/forgot-password/verify")
    public ResponseEntity<Void> verifyForgotPasswordToken(@RequestParam(TOKEN) UUID forgotPasswordToken) {
        maintenanceGate.requireOpenForAccounts();
        authService.verifyForgotPasswordToken(forgotPasswordToken);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordEmailRequest forgotPasswordEmailRequest) {
        maintenanceGate.requireOpenForAccounts();
        authService.forgotPassword(forgotPasswordEmailRequest);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changeForgottenPassword(@Valid @RequestBody ChangeForgottenPasswordRequest changeForgottenPasswordRequest) {
        maintenanceGate.requireOpenForAccounts();
        authService.changeForgottenPassword(changeForgottenPasswordRequest);
        return ResponseEntity.ok().build();
    }
}
