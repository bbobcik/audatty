package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Selects and validates a single dotenv file for a local snippet. */
public final class SnippetEnv {
    private static final int MAX_PARENT_MOVES = 5;

    private SnippetEnv() {}

    public static Map<String, String> load(Path profileDirectory, Path source) throws SnippetFailure {
        if (source == null) return Map.of();
        Path root = profileDirectory.toAbsolutePath().normalize();
        Path directory = source.toAbsolutePath().normalize().getParent();
        for (int moves = 0; directory != null && directory.startsWith(root) && moves <= MAX_PARENT_MOVES; moves++) {
            Path file = directory.resolve(".env");
            try {
                SnippetSourceFiles.within(root, directory);
                if (SnippetSourceFiles.present(file)) return parse(file, SnippetSourceFiles.read(root, file));
            } catch (SnippetFailure invalid) {
                throw invalid;
            } catch (IOException | SecurityException unavailable) {
                throw new SnippetFailure("SNIPPET_ENV_UNAVAILABLE", file, 0,
                        "Make the .env file readable as UTF-8 within the Audatty profile, or move it and try again.");
            }
            if (directory.equals(root)) break;
            directory = directory.getParent();
        }
        return Map.of();
    }

    private static Map<String, String> parse(Path file, String body) throws SnippetFailure {
        var values = new LinkedHashMap<String, String>();
        String[] lines = body.split("\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            if (line.indexOf('\r') >= 0) throw invalid(file, index, "Use LF or CRLF line endings.");
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            int separator = line.indexOf('=');
            if (separator < 1) throw invalid(file, index, "Use a key=value assignment or a # comment.");
            String key = trimHorizontal(line.substring(0, separator));
            if (!SnippetExpressions.validName(key) || key.startsWith(SnippetExpressions.BUILT_IN_PREFIX)) {
                throw invalid(file, index, "Use a valid variable name outside the reserved audatty_ namespace.");
            }
            String value = trimHorizontal(line.substring(separator + 1));
            if (value.startsWith("'") || value.startsWith("\"")) {
                if (value.length() < 2 || value.charAt(value.length() - 1) != value.charAt(0)) {
                    throw invalid(file, index, "Close the quoted value with a matching quote.");
                }
                value = value.substring(1, value.length() - 1);
            }
            if (!SnippetExpressions.validValue(value)) throw invalid(file, index, "Use a single-line value without control characters.");
            if (values.putIfAbsent(key, value) != null) throw invalid(file, index, "Define each variable only once.");
        }
        return Map.copyOf(values);
    }

    private static String trimHorizontal(String input) {
        int start = 0;
        int end = input.length();
        while (start < end && (input.charAt(start) == ' ' || input.charAt(start) == '\t')) start++;
        while (end > start && (input.charAt(end - 1) == ' ' || input.charAt(end - 1) == '\t')) end--;
        return input.substring(start, end);
    }

    private static SnippetFailure invalid(Path file, int index, String correction) {
        return new SnippetFailure("INVALID_SNIPPET_ENV", file, index + 1, "Correct this .env line and review again. " + correction);
    }
}
