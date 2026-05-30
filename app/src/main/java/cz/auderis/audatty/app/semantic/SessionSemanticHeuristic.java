package cz.auderis.audatty.app.semantic;

import java.util.List;

/**
 * Defines the contract for session semantic heuristic integrations in semantic session code.
 */

public interface SessionSemanticHeuristic {

    String id();

    List<SemanticObservation> observe(SemanticHeuristicContext context);

}
