package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.nio.file.Path;

/** A bounded diagnostic suitable for both the operator and the application log. */
public final class SnippetFailure extends IOException {
    private static final long serialVersionUID = 1L;
    private final String reason;
    private final int line;
    private final String recovery;

    public SnippetFailure(String reason, Path path, int line, String recovery) {
        super((path == null ? "" : safePath(path) + (line > 0 ? ":" + line : "") + " — ") + recovery);
        this.reason = reason;
        this.line = line;
        this.recovery = recovery;
    }

    public String reason() { return reason; }

    SnippetFailure sourceLine(Path path, java.util.function.IntUnaryOperator originalLine) {
        return line > 0 ? new SnippetFailure(reason, path, originalLine.applyAsInt(line), recovery) : this;
    }

    private static String safePath(Path path) {
        String text = path.toString().replaceAll("[\\p{Cc}\\p{Cf}]", "?");
        return text.length() <= 512 ? text : "…" + text.substring(text.length() - 511);
    }
}
