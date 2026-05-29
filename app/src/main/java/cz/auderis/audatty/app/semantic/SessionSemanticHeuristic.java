package cz.auderis.audatty.app.semantic;

import java.util.List;

public interface SessionSemanticHeuristic {

    String id();

    List<SemanticObservation> observe(SemanticHeuristicContext context);

}
