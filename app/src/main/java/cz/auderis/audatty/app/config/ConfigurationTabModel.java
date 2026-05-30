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
}
