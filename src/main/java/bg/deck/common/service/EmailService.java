package bg.deck.common.service;

import bg.deck.common.config.EmailDeliveryProperties;
import bg.deck.common.config.TemplateLoader;
import bg.deck.common.constant.LogConstants;
import bg.deck.common.util.EmailMask;
import bg.deck.common.model.EmailConfirmation;
import bg.deck.common.enums.Language;
import bg.deck.common.model.ForgotPassword;
import bg.deck.common.model.User;
import bg.deck.common.model.UserDeletion;
import bg.deck.common.model.event.OutgoingEmail;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static bg.deck.common.constant.Constants.DECK_BG_CONFIRM_EMAIL;
import static bg.deck.common.constant.Constants.DECK_BG_DELETE_ACCOUNT;
import static bg.deck.common.constant.Constants.DECK_BG_EMAIL;
import static bg.deck.common.constant.Constants.DECK_BG_FORGOT_PASSWORD;
import static bg.deck.common.constant.Constants.DECK_BG_PERSONAL;
import static bg.deck.common.constant.Constants.DELETION_TEMPLATE;
import static bg.deck.common.constant.Constants.EMAIL_CONFIRM;
import static bg.deck.common.constant.Constants.EMAIL_CONFIRMATION_LINK;
import static bg.deck.common.constant.Constants.EMAIL_CONFIRMATION_TEMPLATE;
import static bg.deck.common.constant.Constants.EMAIL_DELETE;
import static bg.deck.common.constant.Constants.EMAIL_RESET;
import static bg.deck.common.constant.Constants.EMAIL_SUBJECT_KEY;
import static bg.deck.common.constant.Constants.EMAIL_USERNAME;
import static bg.deck.common.constant.Constants.EMAIL_CONFIRMATION_VALIDITY;
import static bg.deck.common.constant.Constants.EMAIL_VALIDITY;
import static bg.deck.common.constant.Constants.FORGOT_PASSWORD_TEMPLATE;
import static bg.deck.common.constant.Constants.LINK_VALIDITY;
import static bg.deck.common.constant.Constants.MAIL_EXECUTOR;
import static bg.deck.common.constant.Constants.PLURAL_ONE;
import static bg.deck.common.constant.Constants.PLURAL_OTHER;
import static bg.deck.common.constant.Constants.VALIDITY_HOURS;
import static bg.deck.common.constant.Constants.VALIDITY_MINUTES;

/**
 * Sends the account emails — confirmation, new password, deletion — without
 * making the request wait for the mail server.
 *
 * <p>Each email is built completely on the thread that asked for it: the
 * address comes from a lazily loaded user, which cannot be read once the
 * request has finished. Only plain strings cross to the sending thread.
 *
 * <p>It is sent after the caller's transaction commits, so a link is never
 * mailed for a token that was then rolled back; a caller with no transaction
 * has nothing to wait for, and the email goes at once. A failure is logged —
 * there is no request left to fail — and the person can ask again.
 *
 * <p>In the account's own language. A template holds no words, only keys —
 * {@code {{email.confirm.title}}} — filled in from
 * {@code i18n/messages*.properties}; then the username, the link and how long
 * it lasts, which the texts may carry as well.
 */
@Log4j2
@RequiredArgsConstructor
@Service
public class EmailService {

    private final JavaMailSender javaMailSender;
    private final TemplateLoader templateLoader;
    private final ApplicationEventPublisher events;
    private final MessageSource messages;
    private final EmailDeliveryProperties delivery;

    /** A key in a template: lower case and dots, unlike {{USERNAME}} and the rest. */
    private static final Pattern TEXT_KEY = Pattern.compile("\\{\\{([a-z][a-z.-]*)}}");

    public void sendConfirmationEmail(EmailConfirmation emailConfirmation) {
        User user = emailConfirmation.getUser();
        String link = DECK_BG_CONFIRM_EMAIL + emailConfirmation.getConfirmationToken();
        send(user, EMAIL_CONFIRM, EMAIL_CONFIRMATION_TEMPLATE, link, EMAIL_CONFIRMATION_VALIDITY);
    }

    public void sendForgotPasswordEmail(ForgotPassword forgotPassword) {
        String link = DECK_BG_FORGOT_PASSWORD + forgotPassword.getForgotPasswordToken();
        send(forgotPassword.getUser(), EMAIL_RESET, FORGOT_PASSWORD_TEMPLATE, link, LINK_VALIDITY);
    }

    public void sendDeletionEmail(UserDeletion userDeletion) {
        String link = DECK_BG_DELETE_ACCOUNT + userDeletion.getUserDeletionToken();
        send(userDeletion.getUser(), EMAIL_DELETE, DELETION_TEMPLATE, link, LINK_VALIDITY);
    }

    private void send(User user, String kind, String templatePath, String link, Duration validity) {
        Locale locale = localeOf(user);
        String subject = messages.getMessage(kind + EMAIL_SUBJECT_KEY, null, locale);
        String html = fillTexts(templateLoader.load(templatePath), locale)
                .replace(EMAIL_USERNAME, user.getUsername())
                .replace(EMAIL_VALIDITY, inWords(validity, locale))
                .replace(EMAIL_CONFIRMATION_LINK, link);
        queue(user.getEmail(), subject, html);
    }

    /** An account from before languages, or one built without one, reads Bulgarian. */
    private static Locale localeOf(User user) {
        return (user.getLanguage() == null ? Language.BG : user.getLanguage()).locale();
    }

    private String fillTexts(String template, Locale locale) {
        Matcher key = TEXT_KEY.matcher(template);
        StringBuilder out = new StringBuilder(template.length());
        while (key.find()) {
            key.appendReplacement(out, Matcher.quoteReplacement(messages.getMessage(key.group(1), null, locale)));
        }
        key.appendTail(out);
        return out.toString();
    }

    private void queue(String to, String subject, String html) {
        events.publishEvent(new OutgoingEmail(to, subject, html));
    }

    /**
     * Runs off the request thread once the caller's transaction has committed,
     * or straight away when there was none — without {@code fallbackExecution},
     * an email queued outside a transaction would never be sent at all.
     *
     * <p>On {@code mailExecutor}, which is a single thread: several links asked
     * for in a row must arrive in the order they were made, because only the
     * last one still works.
     */
    @Async(MAIL_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void deliver(OutgoingEmail email) {
        if (!delivery.send()) {
            log.info(LogConstants.EMAIL_NOT_SENT, EmailMask.of(email.to()), email.subject());
            return;
        }
        try {
            MimeMessage message = javaMailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.toString());

            helper.setFrom(sender());
            helper.setTo(email.to());
            helper.setSubject(email.subject());
            helper.setText(email.html(), true);
            // When it was asked for, not when the mail server got round to it.
            helper.setSentDate(Date.from(email.queuedAt()));

            javaMailSender.send(message);
            log.info(LogConstants.EMAIL_SENT_LOG, EmailMask.of(email.to()));
        } catch (MessagingException | MailException ex) {
            log.error(LogConstants.EMAIL_SEND_FAILED, EmailMask.of(email.to()), ex);
        }
    }

    /** The sender: DECK BG, from the no-reply address. See DECK_BG_PERSONAL. */
    static InternetAddress sender() throws AddressException {
        // Only letters and a space, so the name needs no quoting at all.
        return new InternetAddress(DECK_BG_PERSONAL + " <" + DECK_BG_EMAIL + ">");
    }

    /**
     * How long the link lasts, in the reader's language, taken from the same
     * constant the server checks against — so the email cannot promise one
     * thing while the server does another. Both languages say "one" for 1 alone.
     */
    String inWords(Duration validity, Locale locale) {
        boolean minutes = validity.toMinutes() < 60;
        long amount = minutes ? validity.toMinutes() : validity.toHours();
        String key = (minutes ? VALIDITY_MINUTES : VALIDITY_HOURS) + (amount == 1 ? PLURAL_ONE : PLURAL_OTHER);
        return messages.getMessage(key, new Object[]{String.valueOf(amount)}, locale);
    }
}
