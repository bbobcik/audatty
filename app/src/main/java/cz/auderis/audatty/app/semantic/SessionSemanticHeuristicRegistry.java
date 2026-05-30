package cz.auderis.audatty.app.semantic;

import java.util.List;
/**
 * Provides session semantic heuristic registry behavior for semantic session code.
 */

public final class SessionSemanticHeuristicRegistry {

    private final List<SessionSemanticHeuristic> heuristics;

    public SessionSemanticHeuristicRegistry(List<SessionSemanticHeuristic> heuristics) {
        this.heuristics = heuristics == null ? List.of() : List.copyOf(heuristics);
    }
    /**
     * Handles the heuristics operation.
     */

    public List<SessionSemanticHeuristic> heuristics() {
        return heuristics;
    }
    /**
     * Handles the observe operation.
     */

    public List<SemanticObservation> observe(SemanticHeuristicContext context) {
        return heuristics.stream()
                .flatMap(heuristic -> heuristic.observe(context).stream())
                .toList();
    }

}
