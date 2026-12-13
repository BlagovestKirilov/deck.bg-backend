package bg.deck.common.exception;

import bg.deck.common.constant.ExceptionConstants;
import lombok.Getter;

import java.time.Instant;

/**
 * An address has been sent as many emails as it may have for now
 * ({@code EmailQuotaService}). Answered 429, with the time the next may go.
 */
@Getter
public class EmailLimitException extends RuntimeException {

    private final Instant availableAt;

    public EmailLimitException(Instant availableAt) {
        super(ExceptionConstants.EMAIL_LIMIT);
        this.availableAt = availableAt;
    }
}
