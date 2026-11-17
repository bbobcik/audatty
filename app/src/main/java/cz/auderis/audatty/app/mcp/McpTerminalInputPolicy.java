package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.settings.McpAccessPreset;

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

}
