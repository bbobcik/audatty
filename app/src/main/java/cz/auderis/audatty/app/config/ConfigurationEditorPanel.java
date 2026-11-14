package cz.auderis.audatty.app.config;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import java.util.List;

/**
 * Modeless configuration editor shell with central save and revert actions.
 */
public final class ConfigurationEditorPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient ConfigurationEditorContext context;
    private final JTabbedPane tabs;
    private final transient List<String> tabIds;

    /**
     * Creates an editor shell around the supplied tabbed content.
     */
    public ConfigurationEditorPanel(ConfigurationEditorContext context, JTabbedPane tabs, List<String> tabIds) {
        super(new MigLayout("insets 0, fill", "[grow]", "[grow][]"));
        this.context = context;
        this.tabs = tabs;
        this.tabIds = List.copyOf(tabIds);
        add(tabs, "grow, wrap");
        add(buttonRow(), "growx");
    }

    private JPanel buttonRow() {
        JPanel panel = new JPanel(new MigLayout("insets 8 0 0 0, fillx", "[grow][][]", ""));
        JButton revertButton = new JButton("Revert");
        revertButton.addActionListener(event -> revertSelectedTab());
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> saveSelectedTab());
        panel.add(revertButton, "skip");
        panel.add(saveButton);
        Runnable updateAvailability = () -> {
            int index = tabs.getSelectedIndex();
            boolean editable = index >= 0 && !context.model(ConfigurationTabModel.class).isReadOnly(tabIds.get(index));
            revertButton.setEnabled(editable);
            saveButton.setEnabled(editable);
        };
        tabs.addChangeListener(event -> updateAvailability.run());
        updateAvailability.run();
        return panel;
    }

    private void saveSelectedTab() {
        int selectedIndex = tabs.getSelectedIndex();
        if (selectedIndex >= 0) {
            String selectedTabId = tabIds.get(selectedIndex);
            context.model(ConfigurationTabModel.class)
                   .save(selectedTabId, context);
        }
    }

    private void revertSelectedTab() {
        int selectedIndex = tabs.getSelectedIndex();
        if (selectedIndex >= 0) {
            String selectedTabId = tabIds.get(selectedIndex);
            context.model(ConfigurationTabModel.class)
                   .revert(selectedTabId, context);
        }
    }
}
