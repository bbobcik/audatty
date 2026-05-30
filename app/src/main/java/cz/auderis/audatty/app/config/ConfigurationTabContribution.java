package cz.auderis.audatty.app.config;

import javax.swing.JComponent;
import java.util.List;

/**
 * Creates one tab in a modular configuration panel.
 */
public interface ConfigurationTabContribution {

    /**
     * Stable tab id used for ordering, tests, and future user preferences.
     */
    String id();

    /**
     * Human-readable tab title.
     */
    String title();

    /**
     * Ordering key within a configuration target.
     */
    int order();

    /**
     * Creates the Swing component for the supplied editor target.
     */
    JComponent create(ConfigurationEditorContext context);

    /**
     * Returns true when the tab should be shown for the target.
     */
    default boolean appliesTo(ConfigurationTarget target) {
        return groups().stream()
                       .allMatch(group -> group.appliesTo(target));
    }

    /**
     * Settings groups represented by this tab.
     */
    List<SettingsGroupDescriptor> groups();
}
