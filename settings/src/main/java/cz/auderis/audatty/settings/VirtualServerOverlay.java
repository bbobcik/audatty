package cz.auderis.audatty.settings;

import java.util.List;

/**
 * Stores Audatty-owned settings for a server whose connection fields are owned externally.
 */
public record VirtualServerOverlay(
        String sourceId,
        String serverKey,
        String presentationTitle,
        InheritableTerminalPreferences terminalPreferences,
        boolean mcpAccessEnabled,
        McpAccessPreset mcpAccessPreset,
        AntiIdleSettings antiIdleSettings,
        SshKeepaliveSettings keepaliveSettings,
        List<PortForwardingRule> portForwardingRules,
        List<ScopedInputSequences.Entry> sequenceEntries,
        List<DisplayAppearanceProfile> displayAppearances
) {
    public VirtualServerOverlay(String sourceId, String serverKey, String presentationTitle,
                                InheritableTerminalPreferences terminalPreferences, boolean mcpAccessEnabled,
                                McpAccessPreset mcpAccessPreset, AntiIdleSettings antiIdleSettings,
                                SshKeepaliveSettings keepaliveSettings, List<PortForwardingRule> portForwardingRules,
                                List<ScopedInputSequences.Entry> sequenceEntries) {
        this(sourceId, serverKey, presentationTitle, terminalPreferences, mcpAccessEnabled, mcpAccessPreset,
                antiIdleSettings, keepaliveSettings, portForwardingRules, sequenceEntries, List.of());
    }

    public VirtualServerOverlay(String sourceId, String serverKey, String presentationTitle,
                                InheritableTerminalPreferences terminalPreferences, boolean mcpAccessEnabled,
                                McpAccessPreset mcpAccessPreset, AntiIdleSettings antiIdleSettings,
                                SshKeepaliveSettings keepaliveSettings, List<PortForwardingRule> portForwardingRules) {
        this(sourceId, serverKey, presentationTitle, terminalPreferences, mcpAccessEnabled, mcpAccessPreset,
                antiIdleSettings, keepaliveSettings, portForwardingRules, List.of());
    }

    public VirtualServerOverlay {
        if (sourceId == null || sourceId.isBlank()) {
            throw new IllegalArgumentException("Virtual server overlay source id must be specified");
        }
        if (serverKey == null || serverKey.isBlank()) {
            throw new IllegalArgumentException("Virtual server overlay server key must be specified");
        }
        if (presentationTitle == null) {
            presentationTitle = "";
        }
        if (terminalPreferences == null) {
            terminalPreferences = InheritableTerminalPreferences.empty();
        }
        if (mcpAccessPreset == null) {
            mcpAccessPreset = McpAccessPreset.fromLegacyFlag(mcpAccessEnabled);
        }
        mcpAccessEnabled = mcpAccessPreset.exposesProfile();
        if (antiIdleSettings == null) {
            antiIdleSettings = AntiIdleSettings.disabled();
        }
        if (keepaliveSettings == null) {
            keepaliveSettings = SshKeepaliveSettings.disabled();
        }
        portForwardingRules = portForwardingRules == null ? List.of() : List.copyOf(portForwardingRules);
        sequenceEntries = ScopedInputSequences.validateEntries(sequenceEntries);
        displayAppearances = DisplayAppearanceProfile.validateProfiles(displayAppearances, false);
    }

    public VirtualServerOverlay withSequenceEntries(List<ScopedInputSequences.Entry> entries) {
        return new VirtualServerOverlay(sourceId, serverKey, presentationTitle, terminalPreferences, mcpAccessEnabled,
                mcpAccessPreset, antiIdleSettings, keepaliveSettings, portForwardingRules, entries, displayAppearances);
    }

    public VirtualServerOverlay withDisplayAppearances(List<DisplayAppearanceProfile> profiles) {
        return new VirtualServerOverlay(sourceId, serverKey, presentationTitle, terminalPreferences, mcpAccessEnabled,
                mcpAccessPreset, antiIdleSettings, keepaliveSettings, portForwardingRules, sequenceEntries, profiles);
    }

    /**
     * Creates an empty overlay for a virtual server identity.
     */
    public static VirtualServerOverlay empty(String sourceId, String serverKey) {
        return new VirtualServerOverlay(
                sourceId,
                serverKey,
                "",
                InheritableTerminalPreferences.empty(),
                false,
                McpAccessPreset.OFF,
                AntiIdleSettings.disabled(),
                SshKeepaliveSettings.disabled(),
                List.of());
    }
}
