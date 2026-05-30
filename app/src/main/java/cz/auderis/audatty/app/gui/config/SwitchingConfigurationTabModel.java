package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationTabModel;

import javax.swing.JComponent;
import java.util.Map;
import java.util.function.Function;

/**
 * Configuration tab model backed by explicit tab-id content factories.
 */
public final class SwitchingConfigurationTabModel implements ConfigurationTabModel {

    private final Map<String, Function<ConfigurationEditorContext, JComponent>> factories;

    public SwitchingConfigurationTabModel(Map<String, Function<ConfigurationEditorContext, JComponent>> factories) {
        this.factories = Map.copyOf(factories);
    }

    @Override
    public JComponent createTabContent(String tabId, ConfigurationEditorContext context) {
        Function<ConfigurationEditorContext, JComponent> factory = factories.get(tabId);
        if (factory == null) {
            throw new IllegalArgumentException("Unsupported configuration tab id: " + tabId);
        }
        return factory.apply(context);
    }
}
