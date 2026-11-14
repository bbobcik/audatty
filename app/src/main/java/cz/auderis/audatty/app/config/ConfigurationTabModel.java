package cz.auderis.audatty.app.config;

import javax.swing.JComponent;

/**
 * Target-specific model that supplies data and commands to configuration tab components.
 */
public interface ConfigurationTabModel {

    /**
     * Creates content for the tab identified by the contribution metadata.
     */
    JComponent createTabContent(String tabId, ConfigurationEditorContext context);

    default boolean isReadOnly(String tabId) {
        return false;
    }

    /**
     * Applies all pending edits owned by the model.
     */
    default void save(ConfigurationEditorContext context) {
    }

    /**
     * Applies pending edits owned by the identified tab.
     */
    default void save(String tabId, ConfigurationEditorContext context) {
        save(context);
    }

    /**
     * Restores editor state from the current backing model.
     */
    default void revert(ConfigurationEditorContext context) {
    }

    /**
     * Restores editor state owned by the identified tab.
     */
    default void revert(String tabId, ConfigurationEditorContext context) {
        revert(context);
    }
}
