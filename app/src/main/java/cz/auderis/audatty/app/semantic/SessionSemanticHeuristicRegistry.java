package cz.auderis.audatty.app.semantic;

import java.util.List;

public final class SessionSemanticHeuristicRegistry {

    private final List<SessionSemanticHeuristic> heuristics;

    public SessionSemanticHeuristicRegistry(List<SessionSemanticHeuristic> heuristics) {
        this.heuristics = heuristics == null ? List.of() : List.copyOf(heuristics);
    }

    public List<SessionSemanticHeuristic> heuristics() {
        return heuristics;
    }

    public List<SemanticObservation> observe(SemanticHeuristicContext context) {
        return heuristics.stream()
                .flatMap(heuristic -> heuristic.observe(context).stream())
                .toList();
    }

}
