package cz.auderis.audatty.app.session;

import java.nio.charset.StandardCharsets;

/** Shared bounds for commands admitted to terminal input. */
public final class PrintableCommand {
    private PrintableCommand() {}

    public static boolean isValid(String command) {
        return command != null && !command.isBlank() && command.length() <= 4096
                && StandardCharsets.UTF_8.newEncoder().canEncode(command)
                && command.getBytes(StandardCharsets.UTF_8).length <= 4096
                && command.codePoints().noneMatch(codePoint -> Character.isISOControl(codePoint)
                        || codePoint == 0x2028 || codePoint == 0x2029);
    }
}
