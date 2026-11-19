package cz.auderis.audatty.app.snippets;

import java.util.Objects;
import java.util.Optional;

/** Installation behavior declared by the effective snippet source. */
public record SnippetInstallSpec(Kind kind, Optional<String> suggestedPath) {
    public enum Kind { MANUAL_ONLY, FILE, INSTALLER }
    public static final SnippetInstallSpec MANUAL_ONLY = new SnippetInstallSpec(Kind.MANUAL_ONLY, Optional.empty());

    public SnippetInstallSpec {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(suggestedPath);
        if (suggestedPath.isPresent() && (kind != Kind.FILE || !validFilePath(suggestedPath.get()))) {
            throw new IllegalArgumentException("A file destination must start with / or ~/ and name a file.");
        }
    }

    public static boolean validFilePath(String path) {
        return (path.startsWith("/") || path.startsWith("~/")) && !path.endsWith("/")
                && !path.endsWith("/.") && !path.endsWith("/..")
                && path.codePoints().noneMatch(Character::isISOControl);
    }
}
