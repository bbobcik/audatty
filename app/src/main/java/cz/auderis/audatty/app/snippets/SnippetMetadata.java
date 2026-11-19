package cz.auderis.audatty.app.snippets;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Optional;
import java.util.Set;

record SnippetMetadata(String name, String description, String type, SnippetInstallSpec installSpec,
                       String body, int preambleLines, int headerLines) {
    private static final String PREFIX = "#~# ";
    private static final Set<String> FIELDS = Set.of("audatty-snippet", "name", "description", "version",
            "template-type", "install-type", "install-path");

    static SnippetMetadata parse(String source, String id, Path path) throws SnippetFailure {
        String[] lines = source.split("\n", -1);
        int first = 0;
        while (first < lines.length && !lines[first].startsWith(PREFIX)
                && (lines[first].isBlank() || lines[first].stripLeading().startsWith("#"))) first++;
        if (first == lines.length || !lines[first].startsWith(PREFIX + "audatty-snippet:")) {
            throw invalid(path, first + 1, "Start the metadata block with #~# audatty-snippet: followed by the snippet ID.");
        }

        var fields = new HashMap<String, String>();
        var fieldLines = new HashMap<String, Integer>();
        int end = first;
        while (end < lines.length && lines[end].startsWith(PREFIX)) {
            String line = lines[end].substring(PREFIX.length());
            int separator = line.indexOf(':');
            if (separator <= 0) throw invalid(path, end + 1, "Use a metadata field followed by a colon and its value.");
            String key = line.substring(0, separator);
            String value = line.substring(separator + 1).strip();
            if (!FIELDS.contains(key) || fields.putIfAbsent(key, value) != null || value.isEmpty()
                    || value.codePoints().anyMatch(Character::isISOControl)) {
                throw invalid(path, end + 1, "Use a known metadata field with one nonblank text value.");
            }
            fieldLines.put(key, end + 1);
            end++;
        }
        if (!id.equals(fields.get("audatty-snippet"))) {
            throw invalid(path, first + 1, "Match the metadata ID to the snippet filename.");
        }
        if (!"1".equals(fields.getOrDefault("version", "1")) || !fields.containsKey("name") || !fields.containsKey("description")) {
            throw invalid(path, first + 1, "Use metadata version 1 and specify a name and description.");
        }
        StringBuilder body = new StringBuilder(source.length());
        for (int i = 0; i < lines.length; i++) {
            if (i < first || i >= end) {
                body.append(lines[i]);
                if (i + 1 < lines.length) body.append('\n');
            }
        }
        var kind = switch (fields.get("install-type")) {
            case null -> SnippetInstallSpec.Kind.MANUAL_ONLY;
            case "file" -> SnippetInstallSpec.Kind.FILE;
            case "installer" -> SnippetInstallSpec.Kind.INSTALLER;
            default -> throw invalid(path, fieldLines.get("install-type"), "Set install-type to file or installer, or omit it for manual review.");
        };
        var destination = Optional.ofNullable(fields.get("install-path"));
        if (destination.isPresent() && (kind != SnippetInstallSpec.Kind.FILE || !SnippetInstallSpec.validFilePath(destination.get()))) {
            throw invalid(path, fieldLines.get("install-path"), "Use install-path only on a file snippet and specify an absolute or ~/ file path.");
        }
        return new SnippetMetadata(fields.get("name"), fields.get("description"), fields.getOrDefault("template-type", "none"),
                new SnippetInstallSpec(kind, destination),
                body.toString(), first, end - first);
    }

    private static SnippetFailure invalid(Path path, int line, String recovery) {
        return new SnippetFailure("INVALID_SNIPPET_HEADER", path, line, recovery);
    }
}
