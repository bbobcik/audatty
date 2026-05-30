package cz.auderis.audatty.app.semantic;

import java.util.List;

/**
 * Carries session terminal identity data across semantic session boundaries.
 */

public record SessionTerminalIdentity(
        String term,
        List<String> environmentVariableNames,
        SessionSemanticProvenance provenance
) {

    public SessionTerminalIdentity {
        if (term == null || term.isBlank()) {
            throw new IllegalArgumentException("Terminal TERM must be specified");
        }
        environmentVariableNames = environmentVariableNames == null ? List.of() : List.copyOf(environmentVariableNames);
        if (provenance == null) {
            throw new IllegalArgumentException("Terminal identity provenance must be specified");
        }
    }

}
