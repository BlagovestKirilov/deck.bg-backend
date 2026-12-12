package bg.deck.common;

import org.springframework.http.HttpMethod;

/** One endpoint the server maps, for the tests that walk them all. */
record Endpoint(HttpMethod method, String pattern) {

    /** The path with every variable filled in, so it can be called. */
    String example() {
        return pattern.replaceAll("\\{[^}]+}", "00000000-0000-0000-0000-000000000001");
    }

    @Override
    public String toString() {
        return method + " " + pattern;
    }
}
