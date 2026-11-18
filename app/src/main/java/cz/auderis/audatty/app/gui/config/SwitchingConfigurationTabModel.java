package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationTabModel;

import javax.swing.JComponent;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JSpinner;
import javax.swing.text.JTextComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Configuration tab model backed by explicit tab-id content factories.
 */
public final class SwitchingConfigurationTabModel implements ConfigurationTabModel {

    private final Map<String, Function<ConfigurationEditorContext, JComponent>> factories = new HashMap<>();
    private final Map<String, TabDraft> drafts = new LinkedHashMap<>();
    private final Set<String> readOnlyTabs = new HashSet<>();
    private final List<Runnable> listeners = new ArrayList<>();
    private Runnable afterSave = () -> {};
    private ConfigurationDraft baseline;
    private MainWindowConfigurationController controller;
    private boolean saving;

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

    void beginDraft(ConfigurationDraft baseline, MainWindowConfigurationController controller) {
        this.baseline = baseline;
        this.controller = controller;
    }

    void afterSave(Runnable refresh) {
        afterSave = refresh;
    }

    void registerDraft(String tabId, Supplier<UnaryOperator<ConfigurationDraft>> prepare,
                       Runnable revert, JComponent... fields) {
        var draft = new TabDraft(prepare, revert, fields);
        drafts.put(tabId, draft);
        Arrays.stream(fields).forEach(this::watch);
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
    public boolean isDirty(String tabId) {
        var draft = drafts.get(tabId);
        return draft != null && !draft.initialValues.equals(draft.values());
    }

    @Override
    public void addDraftListener(Runnable listener) {
        listeners.add(listener);
    }

    @Override
    public boolean saveAll(ConfigurationEditorContext context, BiConsumer<String, String> invalid) {
        if (saving) return false;
        var prepared = new ArrayList<UnaryOperator<ConfigurationDraft>>();
        for (var entry : drafts.entrySet()) {
            if (!isDirty(entry.getKey())) continue;
            try {
                prepared.add(entry.getValue().prepare.get());
            } catch (IllegalArgumentException failure) {
                invalid.accept(entry.getKey(), failure.getMessage());
                return false;
            }
        }
        var candidate = baseline;
        for (var apply : prepared) candidate = apply.apply(candidate);
        saving = true;
        try {
            if (!java.util.Objects.equals(baseline, candidate)
                    && !controller.commitDraft(context.owner(), context.target(), baseline, candidate)) return false;
            baseline = candidate;
            revertAll();
            afterSave.run();
            return true;
        } finally {
            saving = false;
        }
    }

    @Override
    public void revertAll() {
        drafts.values().forEach(TabDraft::reset);
        changed();
    }

    private void changed() {
        listeners.forEach(Runnable::run);
    }

    private void watch(JComponent field) {
        switch (field) {
            case JTextComponent text -> text.getDocument().addDocumentListener(
                    (ConfigurationFormFields.SimpleDocumentListener) this::changed);
            case JComboBox<?> box -> box.addItemListener(event -> changed());
            case DisplayAppearanceButton button -> button.addPropertyChangeListener(DisplayAppearanceButton.PROFILES, _ -> changed());
            case AbstractButton button -> button.addItemListener(event -> changed());
            case ForwardingRulesEditor rules -> rules.addChangeListener(this::changed);
            case ScopedNotificationsPanel notifications -> notifications.addPropertyChangeListener(
                    ScopedNotificationsPanel.POLICY, _ -> changed());
            case JSpinner.DefaultEditor editor -> {
                editor.getTextField().setFocusLostBehavior(javax.swing.JFormattedTextField.PERSIST);
                watch(editor.getTextField());
            }
            default -> throw new IllegalArgumentException("Unsupported draft field " + field.getClass().getSimpleName());
        }
    }

    private static Object value(JComponent field) {
        return switch (field) {
            case JTextComponent text -> text.getText();
            case JComboBox<?> box -> box.getSelectedItem();
            case DisplayAppearanceButton button -> button.profiles();
            case AbstractButton button -> button.isSelected();
            case ForwardingRulesEditor rules -> rules.rules();
            case ScopedNotificationsPanel notifications -> notifications.policy();
            case JSpinner.DefaultEditor editor -> value(editor.getTextField());
            default -> throw new IllegalArgumentException("Unsupported draft field " + field.getClass().getSimpleName());
        };
    }

    private static final class TabDraft {
        private final Supplier<UnaryOperator<ConfigurationDraft>> prepare;
        private final Runnable revert;
        private final JComponent[] fields;
        private List<Object> initialValues;

        private TabDraft(Supplier<UnaryOperator<ConfigurationDraft>> prepare, Runnable revert, JComponent[] fields) {
            this.prepare = prepare;
            this.revert = revert;
            this.fields = fields;
            initialValues = values();
        }

        private List<Object> values() {
            return Arrays.stream(fields).map(SwitchingConfigurationTabModel::value).toList();
        }

        private void reset() {
            revert.run();
            initialValues = values();
        }
    }
}
