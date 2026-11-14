package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationTabModel;

import javax.swing.JComponent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Configuration tab model backed by explicit tab-id content factories.
 */
public final class SwitchingConfigurationTabModel implements ConfigurationTabModel {

    private final Map<String, Function<ConfigurationEditorContext, JComponent>> factories = new HashMap<>();
    private final Map<String, Runnable> saveActions = new HashMap<>();
    private final Map<String, Runnable> revertActions = new HashMap<>();
    private final Set<String> readOnlyTabs = new HashSet<>();

    public SwitchingConfigurationTabModel(Map<String, Function<ConfigurationEditorContext, JComponent>> factories) {
        this.factories.putAll(factories);
    }

    public SwitchingConfigurationTabModel() {
    }

    /**
     * Registers the content factory for a tab id.
     */
    public void registerTab(String tabId, Function<ConfigurationEditorContext, JComponent> factory) {
        factories.put(tabId, factory);
    }

    public void registerReadOnlyTab(String tabId, Function<ConfigurationEditorContext, JComponent> factory) {
        registerTab(tabId, factory);
        readOnlyTabs.add(tabId);
    }

    @Override
    public boolean isReadOnly(String tabId) {
        return readOnlyTabs.contains(tabId);
    }

    /**
     * Registers the central save action for a tab id.
     */
    public void registerSaveAction(String tabId, Runnable action) {
        saveActions.put(tabId, action);
    }

    /**
     * Registers the central revert action for a tab id.
     */
    public void registerRevertAction(String tabId, Runnable action) {
        revertActions.put(tabId, action);
    }

    @Override
    public JComponent createTabContent(String tabId, ConfigurationEditorContext context) {
        Function<ConfigurationEditorContext, JComponent> factory = factories.get(tabId);
        if (factory == null) {
            throw new IllegalArgumentException("Unsupported configuration tab id: " + tabId);
        }
        return factory.apply(context);
    }

    @Override
    public void save(String tabId, ConfigurationEditorContext context) {
        Runnable action = saveActions.get(tabId);
        if (action != null) {
            action.run();
        }
    }

    @Override
    public void revert(String tabId, ConfigurationEditorContext context) {
        Runnable action = revertActions.get(tabId);
        if (action != null) {
            action.run();
        }
    }
}
