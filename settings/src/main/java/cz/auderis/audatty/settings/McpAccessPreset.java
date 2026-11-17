package cz.auderis.audatty.settings;

/**
 * Saved-profile MCP exposure level.
 *
 * <p>The preset is intentionally coarse so the first control-plane UI avoids a
 * surprising per-capability matrix while the implementation can still map the
 * value to internal permission checks.</p>
 */
public enum McpAccessPreset {
    OFF,
    READ_ONLY,
    CONTROL_AND_PROBES,
    REVIEWED_CONTROL_AND_PROBES;

    /**
     * Handles the from legacy flag operation.
     */
    public static McpAccessPreset fromLegacyFlag(boolean enabled) {
        return enabled ? READ_ONLY : OFF;
    }

    /**
     * Returns whether exposes profile is true for the current state.
     */
    public boolean exposesProfile() {
        return this != OFF;
    }

    /**
     * Returns whether allows control is true for the current state.
     */
    public boolean allowsControl() {
        return this == CONTROL_AND_PROBES || this == REVIEWED_CONTROL_AND_PROBES;
    }

    public boolean allowsDirectInput() {
        return this == CONTROL_AND_PROBES;
    }

    /**
     * Returns whether allows probes is true for the current state.
     */
    public boolean allowsProbes() {
        return allowsControl();
    }
}
