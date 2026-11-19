package cz.auderis.audatty.app.snippets;

import java.util.Optional;

public record SnippetMigrationChoice(String candidateId, boolean move, boolean rename, boolean commentOut,
                                     Optional<String> directory, Optional<String> basename) {
    public SnippetMigrationChoice {
        if (!candidateId.matches("[a-zA-Z0-9_-]{1,64}")) throw new IllegalArgumentException("Invalid candidate");
        if (move && directory.isEmpty() || rename && basename.isEmpty()) throw new IllegalArgumentException("Missing migration destination");
    }
    @Override public String toString() { return "Migration selection"; }
}
