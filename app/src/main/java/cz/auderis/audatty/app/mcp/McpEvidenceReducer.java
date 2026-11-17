package cz.auderis.audatty.app.mcp;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public final class McpEvidenceReducer {
    private McpEvidenceReducer() {}

    record CountedLine(String text, int occurrences) {}

    static List<CountedLine> collapseAdjacentLines(String text) {
        var result = new ArrayList<CountedLine>();
        text.lines().forEach(line -> {
            if (result.isEmpty() || !result.getLast().text().equals(line)) {
                result.add(new CountedLine(line, 1));
            } else {
                var previous = result.removeLast();
                result.add(new CountedLine(line, previous.occurrences() + 1));
            }
        });
        return List.copyOf(result);
    }

    public static String format(String text) {
        return collapseAdjacentLines(text).stream()
                .map(line -> line.occurrences() == 1 ? line.text() : line.text() + " [repeated " + line.occurrences() + " times]")
                .collect(Collectors.joining("\n"));
    }
}
