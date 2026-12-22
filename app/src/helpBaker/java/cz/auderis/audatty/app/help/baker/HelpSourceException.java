package cz.auderis.audatty.app.help.baker;

import java.nio.file.Path;

/** Reports a problem in a help source as {@code file:line: message}. */
public final class HelpSourceException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    HelpSourceException(Path file, int line, String message) {
        super(file + ":" + line + ": " + message);
    }
}
