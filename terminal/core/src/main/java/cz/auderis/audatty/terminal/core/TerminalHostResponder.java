package cz.auderis.audatty.terminal.core;

import java.util.Optional;

/**
 * Channel through which the parser answers terminal queries from the remote
 * application, such as device attributes, cursor position reports, mode
 * reports, and dynamic color queries.
 * <p>
 * The parser produces complete reply sequences; implementations deliver the
 * bytes to the session input path.
 * Implementations must not interpret reply bytes as user input for policy,
 * paste inspection, or command-editing heuristics.
 */
@FunctionalInterface
public interface TerminalHostResponder {

    /**
     * Responder that drops every reply.
     */
    TerminalHostResponder IGNORE = bytes -> {
    };

    /**
     * Delivers one complete reply sequence to the remote application.
     */
    void reply(byte[] bytes);

    /**
     * Returns the current value of an xterm dynamic color for OSC 10 (text
     * foreground), 11 (text background), or 12 (cursor) queries.
     * An empty result suppresses the reply.
     */
    default Optional<TerminalColor.Rgb> dynamicColor(int oscCode) {
        return Optional.empty();
    }
}
