package bg.deck.common.model.request;

import bg.deck.common.enums.Language;

/**
 * Play as a guest: the computer only, no account.
 *
 * @param language the language the page is in; none reads Bulgarian
 */
public record GuestRequest(Language language) {
}
