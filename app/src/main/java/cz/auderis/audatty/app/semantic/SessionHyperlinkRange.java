package cz.auderis.audatty.app.semantic;

import java.time.Instant;

/**
 * Carries session hyperlink range data across semantic session boundaries.
 */

public record SessionHyperlinkRange(
        String uri,
        String id,
        int startColumn,
        int startRow,
        int endColumn,
        int endRow,
        Instant observedAt,
        SessionSemanticProvenance provenance) {

    public SessionHyperlinkRange {
        if (uri == null) {
            uri = "";
        }
        if (id == null) {
            id = "";
        }
        startColumn = Math.max(-1, startColumn);
        startRow = Math.max(-1, startRow);
        endColumn = Math.max(-1, endColumn);
        endRow = Math.max(-1, endRow);
        if (observedAt == null) {
            throw new IllegalArgumentException("Hyperlink observation time must be specified");
        }
        if (provenance == null) {
            throw new IllegalArgumentException("Hyperlink provenance must be specified");
        }
    }

    /**
     * Handles the uri scheme operation.
     */
    public String uriScheme() {
        int delimiter = uri.indexOf(':');
        if (delimiter <= 0) {
            return "";
        }
        return uri.substring(0, delimiter)
                  .toLowerCase(java.util.Locale.ROOT);
    }

}
