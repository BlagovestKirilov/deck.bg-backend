package bg.deck.common.service;

import bg.deck.common.constant.Constants;
import bg.deck.common.constant.ExceptionConstants;
import bg.deck.common.constant.LogConstants;
import bg.deck.common.enums.EmailConfirmationStatus;
import bg.deck.common.enums.Language;
import bg.deck.common.model.Guest;
import bg.deck.common.enums.ForgotPasswordStatus;
import bg.deck.common.enums.TokenKind;
import bg.deck.common.exception.EmailNotConfirmedException;
import bg.deck.common.exception.InvalidCredentialsException;
import bg.deck.common.exception.TooManyAttemptsException;
import bg.deck.common.exception.InvalidLinkException;
import bg.deck.common.exception.InvalidPasswordException;
import bg.deck.common.exception.InvalidTokenException;
import bg.deck.common.exception.UserAlreadyExistsException;
import bg.deck.common.model.EmailConfirmation;
import bg.deck.common.model.ForgotPassword;
import bg.deck.common.model.User;
import bg.deck.common.model.request.ChangeForgottenPasswordRequest;
import bg.deck.common.model.request.ForgotPasswordEmailRequest;
import bg.deck.common.model.request.LoginRequest;
import bg.deck.common.model.request.RegisterRequest;
import bg.deck.common.model.response.AuthResponse;
import bg.deck.common.util.EmailMask;
import bg.deck.common.util.TokenFingerprint;
import bg.deck.common.util.UserMapper;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static bg.deck.common.constant.Constants.CF_CONNECTING_IP;
import static bg.deck.common.constant.LogConstants.SUCCESSFUL_LOGIN_LOG;
import static bg.deck.common.constant.LogConstants.SUCCESSFUL_REGISTER_LOG;
import static bg.deck.common.constant.LogConstants.TRY_LOGIN_LOG;
import static bg.deck.common.constant.LogConstants.TRY_REGISTER_LOG;

@Log4j2
@Transactional
@RequiredArgsConstructor
@Service
public class AuthService {

    private final UserAccountService userAccountService;
    private final ForgotPasswordService forgotPasswordService;
    private final EmailConfirmationService emailConfirmationService;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final JwtService jwtService;
    private final EmailService emailService;
    private final LoginAttemptService loginAttemptService;
    private final GuestService guestService;
    private final EmailQuotaService emailQuota;

    /**
     * A hash to check a password against when there is no such account, so
     * the answer takes as long as it does for one that exists: the time a
     * sign-in takes must not say which names are taken. Made on first use.
     */
    private volatile String noAccountHash;

    public AuthResponse login(LoginRequest loginRequest, HttpServletRequest request) {
        log.info(TRY_LOGIN_LOG, loginRequest.username());

        // Too many wrong passwords lately: no sign-in is taken, right or wrong,
        // so a guessing run learns nothing from the one that would have worked.
        if (loginAttemptService.isLocked(loginRequest.username())) {
            throw new TooManyAttemptsException(loginRequest.username());
        }
        Optional<User> account = userAccountService.findByUsername(loginRequest.username());
        String hash = account.map(User::getPassword).orElseGet(this::noAccountHash);
        boolean matches = passwordEncoder.matches(loginRequest.password(), hash);
        if (account.isEmpty() || !matches) {
            loginAttemptService.failed(loginRequest.username());
            throw new InvalidCredentialsException(loginRequest.username());
        }
        loginAttemptService.succeeded(loginRequest.username());
        User user = account.get();

        log.info(SUCCESSFUL_LOGIN_LOG, loginRequest.username());

        user.setIpAddress(request.getHeader(CF_CONNECTING_IP));
        userAccountService.save(user);
        userAccountService.markSeen(user.getUsername());

        return AuthResponse.builder()
                .status(HttpStatus.OK.getReasonPhrase())
                .message(LogConstants.SUCCESSFUL_LOGIN)
                .token(jwtService.generateToken(user))
                .refreshToken(jwtService.generateRefreshToken(user))
                .build();
    }

    public AuthResponse register(RegisterRequest registerRequest) {
        log.info(TRY_REGISTER_LOG, registerRequest.username());

        if (userAccountService.existsByUsername(registerRequest.username())) {
            throw new UserAlreadyExistsException(registerRequest.username());
        }

        // An address that already has an account gets the same answer as a
        // new one - otherwise this form tells anyone which addresses are
        // registered here. Nothing is mailed either: anyone can type an
        // address, and its owner should not get mail for that. An owner
        // who forgot the account has sign-in and "forgotten password".
        Optional<User> owner = userAccountService.findByEmail(registerRequest.email());
        if (owner.isPresent()) {
            // The same work as a real registration, so the time does not tell either.
            passwordEncoder.encode(registerRequest.password());
            log.info(LogConstants.REGISTER_EMAIL_TAKEN, registerRequest.username());
            return AuthResponse.builder()
                    .status(HttpStatus.OK.getReasonPhrase())
                    .message(LogConstants.SUCCESSFUL_REGISTER)
                    .build();
        }

        User user = userMapper.toEntity(registerRequest);
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        userAccountService.save(user);


        EmailConfirmation emailConfirmation = emailConfirmationService.issueFor(user);

        // Registration is never refused for the limit: the account is made,
        // and the email can be asked for again from the settings later.
        if (emailQuota.tryTake(user.getEmail())) {
            emailService.sendConfirmationEmail(emailConfirmation);
        } else {
            log.warn(LogConstants.EMAIL_LIMIT_SKIPPED, EmailMask.of(user.getEmail()));
        }

        log.info(SUCCESSFUL_REGISTER_LOG, registerRequest.username());

        return AuthResponse.builder()
                .status(HttpStatus.OK.getReasonPhrase())
                .message(LogConstants.SUCCESSFUL_REGISTER)
                .build();
    }

    private String noAccountHash() {
        String hash = noAccountHash;
        if (hash == null) {
            hash = passwordEncoder.encode(UUID.randomUUID().toString());
            noAccountHash = hash;
        }
        return hash;
    }

    /**
     * A guest: a made-up name and a session that plays the computer and
     * nothing else. No account, so nothing to sign in to later; registering
     * is a new start.
     */
    public AuthResponse guest(Language language) {
        Guest guest = guestService.create(language);
        return AuthResponse.builder()
                .status(HttpStatus.OK.getReasonPhrase())
                .message(LogConstants.GUEST_STARTED)
                .token(jwtService.generateGuestToken(guest.getUsername()))
                .refreshToken(jwtService.generateGuestRefreshToken(guest.getUsername()))
                .username(guest.getUsername())
                .build();
    }

    public AuthResponse refreshToken(String refreshToken) {
        String username;
        boolean guest;
        try {
            username = jwtService.extractUsername(refreshToken);
            guest = jwtService.isGuest(refreshToken);
        } catch (JwtException | IllegalArgumentException ex) {
            // Expired, tampered with, or not a token at all: one answer for all
            // three, and none of them a fault of this server. It used to escape
            // as a 500 carrying the library's exception name.
            log.warn(LogConstants.REFRESH_TOKEN_UNREADABLE, ex.getClass().getSimpleName());
            throw new InvalidTokenException();
        }

        log.info(LogConstants.TRY_REFRESH_TOKEN, username);

        if (guest) {
            if (!jwtService.accepts(refreshToken, TokenKind.REFRESH)) {
                throw new InvalidTokenException();
            }
            guestService.markSeen(username);
            return AuthResponse.builder()
                    .status(HttpStatus.OK.getReasonPhrase())
                    .message(LogConstants.SUCCESSFUL_REFRESH_TOKEN)
                    .token(jwtService.generateGuestToken(username))
                    .refreshToken(jwtService.generateGuestRefreshToken(username))
                    .username(username)
                    .build();
        }

        User user = userAccountService.findByUsername(username)
                .orElseThrow(() -> new InvalidCredentialsException(username));

        if (username != null && jwtService.accepts(refreshToken, TokenKind.REFRESH)) {

            log.info(LogConstants.SUCCESSFUL_REFRESH_TOKEN);
            // A refresh is a visit: a player who stays signed in never logs in again.
            userAccountService.markSeen(user.getUsername());

            return AuthResponse.builder()
                    .status(HttpStatus.OK.getReasonPhrase())
                    .message(LogConstants.SUCCESSFUL_REFRESH_TOKEN)
                    .token(jwtService.generateToken(user))
                    .refreshToken(jwtService.generateRefreshToken(user))
                    .build();
        }

        throw new InvalidTokenException();
    }

    public boolean confirmEmail(UUID confirmationToken) {
        log.info(LogConstants.EMAIL_CONFIRMATION_ATTEMPT, TokenFingerprint.of(confirmationToken));

        Optional<EmailConfirmation> optionalEmailConfirmation =
                emailConfirmationService.findPending(confirmationToken);

        if (optionalEmailConfirmation.isEmpty()) {
            return alreadyConfirmed(confirmationToken);
        }

        EmailConfirmation emailConfirmation = optionalEmailConfirmation.get();

        if (emailConfirmation.isOlderThan(Constants.EMAIL_CONFIRMATION_VALIDITY)) {
            emailConfirmation.setStatus(EmailConfirmationStatus.EXPIRED);
            emailConfirmationService.save(emailConfirmation);
            log.warn(LogConstants.LINK_EXPIRED, TokenFingerprint.of(confirmationToken));
            return false;
        }

        if (emailConfirmation.getUser() == null) {
            log.warn(LogConstants.EMAIL_CONFIRMATION_TOKEN_NOT_FOUND, TokenFingerprint.of(confirmationToken));
            return false;
        }

        emailConfirmation.setStatus(EmailConfirmationStatus.CONFIRMED);
        emailConfirmation.getUser().setIsEmailConfirmed(true);

        emailConfirmationService.save(emailConfirmation);

        log.info(
                LogConstants.EMAIL_CONFIRMED_SUCCESSFULLY,
                TokenFingerprint.of(confirmationToken),
                emailConfirmation.getUser().getUsername()
        );

        return true;
    }

    /**
     * Whether a link that is no longer open is one that did its work: opened a
     * second time, it says the address is confirmed, which it is, rather than
     * that the link is invalid.
     */
    private boolean alreadyConfirmed(UUID confirmationToken) {
        Optional<User> confirmed = emailConfirmationService.findConfirmed(confirmationToken)
                .map(EmailConfirmation::getUser)
                .filter(user -> Boolean.TRUE.equals(user.getIsEmailConfirmed()));

        if (confirmed.isEmpty()) {
            log.warn(LogConstants.EMAIL_CONFIRMATION_TOKEN_NOT_FOUND, TokenFingerprint.of(confirmationToken));
            return false;
        }

        log.info(LogConstants.EMAIL_ALREADY_CONFIRMED,
                TokenFingerprint.of(confirmationToken), confirmed.get().getUsername());
        return true;
    }

    public void forgotPassword(ForgotPasswordEmailRequest forgotPasswordEmailRequest) {
        String email = forgotPasswordEmailRequest.email();

        log.info(LogConstants.FORGOT_PASSWORD_STARTED, EmailMask.of(email));

        // Counted before anything is looked up, whether or not an account has
        // the address - a refusal must not tell which addresses are real.
        emailQuota.take(email);

        Optional<User> account = userAccountService.findByEmail(email)
                .filter(user -> Boolean.TRUE.equals(user.getIsEmailConfirmed()));

        // An address with no account, and one with an unconfirmed account, get
        // the same answer as one that exists: otherwise this endpoint tells
        // anyone who asks which addresses are registered here, which is a list
        // worth having before a password-guessing run.
        if (account.isEmpty()) {
            log.warn(LogConstants.FORGOT_PASSWORD_EMAIL_NOT_CONFIRMED, EmailMask.of(email));
            return;
        }

        // Asking again ends the link before it: only the newest one works.
        ForgotPassword forgotPassword = forgotPasswordService.issueFor(account.get());

        emailService.sendForgotPasswordEmail(forgotPassword);

        log.info(LogConstants.FORGOT_PASSWORD_EMAIL_SENT, EmailMask.of(email));
    }

    public void changeForgottenPassword(ChangeForgottenPasswordRequest changeForgottenPasswordRequest) {
        ForgotPassword forgotPassword = pendingForgotPassword(changeForgottenPasswordRequest.token());

        User user = forgotPassword.getUser();

        log.info(LogConstants.PASSWORD_CHANGE_STARTED, user.getUsername());

        if (Boolean.FALSE.equals(user.getIsEmailConfirmed())) {
            log.warn(LogConstants.EMAIL_NOT_CONFIRMED, user.getUsername());
            throw new EmailNotConfirmedException(user.getEmail());
        }

        if (passwordEncoder.matches(changeForgottenPasswordRequest.newPassword(), user.getPassword())) {
            log.warn(LogConstants.SAME_PASSWORD, user.getUsername());
            throw new InvalidPasswordException(ExceptionConstants.SAME_PASSWORD);
        }

        user.setPassword(passwordEncoder.encode(changeForgottenPasswordRequest.newPassword()));
        // Whoever was signed in with the old password is signed out: a reset
        // is what somebody does when the account may be in other hands.
        userAccountService.endSessions(user);
        userAccountService.save(user);

        forgotPassword.setStatus(ForgotPasswordStatus.SUCCESS);
        forgotPasswordService.save(forgotPassword);
        // The owner is back in: wrong passwords from before no longer count.
        loginAttemptService.succeeded(user.getUsername());

        log.info(LogConstants.PASSWORD_CHANGE_SUCCESS, user.getUsername());
    }

    public void verifyForgotPasswordToken(UUID token) {
        pendingForgotPassword(token);
    }

    /**
     * The reset still open under this token, or no reset at all.
     *
     * <p>A link that has outlived {@link Constants#LINK_VALIDITY} is retired on
     * the way past, so the row says what the answer already was and a second
     * attempt takes the short path.
     */
    private ForgotPassword pendingForgotPassword(UUID token) {
        ForgotPassword forgotPassword = forgotPasswordService.findPending(token)
                .orElseThrow(InvalidLinkException::new);

        if (forgotPassword.isOlderThan(Constants.LINK_VALIDITY)) {
            forgotPassword.setStatus(ForgotPasswordStatus.EXPIRED);
            forgotPasswordService.save(forgotPassword);
            log.warn(LogConstants.LINK_EXPIRED, TokenFingerprint.of(token));
            throw new InvalidLinkException();
        }

        return forgotPassword;
    }
}
