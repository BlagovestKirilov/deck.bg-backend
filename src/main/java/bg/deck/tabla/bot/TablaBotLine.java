package bg.deck.tabla.bot;

import bg.deck.tabla.engine.Hop;

import java.util.List;

/**
 * One way of playing a roll, as {@link TablaBotBrain} weighs it: the hops,
 * in order, and how good the position they leave is.
 */
record TablaBotLine(List<Hop> hops, double score) {
}
