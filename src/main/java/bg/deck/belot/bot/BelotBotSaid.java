package bg.deck.belot.bot;

import bg.deck.belot.enums.DeclarationKind;
import bg.deck.belot.enums.Seat;
import bg.deck.belot.enums.Suit;

/**
 * Something a seat announced out loud, as the whole table heard it: a
 * sequence or a carré by its kind alone, a belote with the suit of the king
 * or queen it was said with.
 *
 * @param seat who said it
 * @param kind what was said
 * @param suit the suit of a belote; null for everything else, which names none
 */
record BelotBotSaid(Seat seat, DeclarationKind kind, Suit suit) {
}
