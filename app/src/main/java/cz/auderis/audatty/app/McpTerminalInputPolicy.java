package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.McpAccessPreset;

import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;

final class McpTerminalInputPolicy {
    static final String REVIEW_REQUIRED = "REVIEW_REQUIRED";
    static final String STAGE_COMMAND = "Use terminal.command.stage with a control grant and a supported idle shell prompt.";

    private McpTerminalInputPolicy() {}

    static String denial(McpAccessPreset preset, boolean staged, BooleanSupplier grant) {
        if (!staged && preset == McpAccessPreset.REVIEWED_CONTROL_AND_PROBES) {
            return REVIEW_REQUIRED;
        }
        if (!preset.allowsControl() || !grant.getAsBoolean()) {
            return "CONTROL_GRANT_REQUIRED";
        }
        return "";
    }

    static boolean printableCommand(String command) {
        return command != null && !command.isBlank() && command.length() <= 4096
                && StandardCharsets.UTF_8.newEncoder().canEncode(command)
                && command.getBytes(StandardCharsets.UTF_8).length <= 4096
                && command.codePoints().noneMatch(codePoint -> Character.isISOControl(codePoint)
                        || codePoint == 0x2028 || codePoint == 0x2029);
    }
}
