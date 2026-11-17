package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import org.slf4j.Logger;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Pairs OSC 8 markers into bounded semantic hyperlink ranges. */
final class SessionHyperlinkObservations {
    private final int recentEventLimit;
    private final Logger log;
    private final List<SessionHyperlinkRange> recentHyperlinkRanges = new ArrayList<>();
    private PendingHyperlink pendingHyperlink;

    SessionHyperlinkObservations(int recentEventLimit, Logger log) {
        this.recentEventLimit = recentEventLimit;
        this.log = log;
    }

    List<SessionHyperlinkRange> ranges() {
        return List.copyOf(recentHyperlinkRanges);
    }

    void observe(TerminalSemanticEvent event, Instant now) {
        boolean active = Boolean.parseBoolean(event.attributes()
                                                   .getOrDefault("active", "false"));
        if (active) {
            pendingHyperlink = new PendingHyperlink(
                    event.attributes()
                         .getOrDefault("uri", ""),
                    event.attributes()
                         .getOrDefault("id", ""),
                    parsePosition(event.attributes()
                                       .get("column")),
                    parsePosition(event.attributes()
                                       .get("row")));
            return;
        }
        if (pendingHyperlink == null) {
            return;
        }
        SessionSemanticProvenance provenance = new SessionSemanticProvenance(
                "OSC8",
                SemanticObservationConfidence.MEDIUM,
                now);
        recentHyperlinkRanges.add(new SessionHyperlinkRange(
                pendingHyperlink.uri(),
                pendingHyperlink.id(),
                pendingHyperlink.startColumn(),
                pendingHyperlink.startRow(),
                parsePosition(event.attributes()
                                   .get("column")),
                parsePosition(event.attributes()
                                   .get("row")),
                now,
                provenance));
        while (recentHyperlinkRanges.size() > recentEventLimit) {
            recentHyperlinkRanges.removeFirst();
        }
        pendingHyperlink = null;
    }

    /**
     * Parses the parse position value from user or protocol input.
     */
    private int parsePosition(String value) {
        if (value == null || value.isBlank()) {
            return -1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring invalid semantic terminal position value={}", value, exception);
            return -1;
        }
    }

    /**
     * Carries pending hyperlink data across semantic session boundaries.
     */
    private record PendingHyperlink(String uri, String id, int startColumn, int startRow) {
    }
}
