package cz.auderis.audatty.app.config;

import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;

import java.util.Set;

/**
 * Describes the current object being edited by modular configuration tabs.
 */
public record ConfigurationTarget(
        ConfigurationScope scope,
        String sourceId,
        String nodeId,
        String displayName,
        Set<ConfigurationEditCapability> editCapabilities
) {

    public ConfigurationTarget {
        if (scope == null) {
            throw new IllegalArgumentException("Configuration target scope must be specified");
        }
        if (sourceId == null) {
            sourceId = "";
        }
        if (nodeId == null) {
            nodeId = "";
        }
        if (displayName == null) {
            displayName = "";
        }
        editCapabilities = editCapabilities == null ? Set.of() : Set.copyOf(editCapabilities);
    }

    /**
     * Returns true when the target allows the supplied edit capability.
     */
    public boolean canEdit(ConfigurationEditCapability capability) {
        return editCapabilities.contains(capability);
    }
}
