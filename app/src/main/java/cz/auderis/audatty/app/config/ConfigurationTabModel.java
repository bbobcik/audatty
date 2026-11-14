package cz.auderis.audatty.app.config;

import javax.swing.JComponent;
import java.util.function.BiConsumer;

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

    default boolean isDirty(String tabId) { return false; }

    default void addDraftListener(Runnable listener) { }

    default boolean saveAll(ConfigurationEditorContext context, BiConsumer<String, String> invalid) { return true; }

    default void revertAll() { }
}
