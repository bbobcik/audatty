package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalScreen;

import java.time.Instant;
import java.util.Optional;

/**
 * Carries semantic heuristic context data across semantic session boundaries.
 */

public record SemanticHeuristicContext(
        Optional<String> profileId,
        Optional<String> sshTarget,
        TerminalScreen terminalScreen,
        Instant observedAt) {

    public SemanticHeuristicContext {
        profileId = profileId == null ? Optional.empty() : profileId;
        sshTarget = sshTarget == null ? Optional.empty() : sshTarget;
        if (observedAt == null) {
            throw new IllegalArgumentException("Observation time must be specified");
        }
    }

}
