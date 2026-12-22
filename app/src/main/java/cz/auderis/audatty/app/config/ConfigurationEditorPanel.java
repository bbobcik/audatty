package cz.auderis.audatty.app.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.SettingsTabs;
import net.miginfocom.swing.MigLayout;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import java.util.List;

/**
 * Modeless configuration editor shell with central save and revert actions.
 */
@Slf4j
public final class ConfigurationEditorPanel extends JPanel {

    public interface SequenceEditor {
        JComponent view();
        boolean hasDraft();
        void discardDraft();
        boolean canLeave();
    }

    private static final long serialVersionUID = 1L;

    private final transient ConfigurationEditorContext context;
    private final SettingsTabs tabs;
    private final transient List<String> tabIds;
    private final transient List<String> titles;
    private final transient ConfigurationTabModel model;
    private final JLabel feedback = new JLabel(" ");
    private transient SequenceEditor sequenceEditor;
    private boolean confirmingLeave;

    /**
     * Creates an editor shell around the supplied tabbed content.
     */
    public ConfigurationEditorPanel(ConfigurationEditorContext context, SettingsTabs tabs, List<String> tabIds) {
        super(new MigLayout("insets 0, fill, gap 0", "[0,grow,fill]", "[][0,grow][]"));
        this.context = context;
        this.tabs = tabs;
        this.tabIds = List.copyOf(tabIds);
        this.titles = java.util.stream.IntStream.range(0, tabs.getTabCount()).mapToObj(tabs::getTitleAt).toList();
        this.model = context.model(ConfigurationTabModel.class);
        add(tabs, "cell 0 1, grow, wmin 0, hmin 0");
        add(buttonRow(), "cell 0 2, growx");
    }

    public void addHeader(JComponent header) {
        add(header, "cell 0 0, growx, wmin 0");
    }

    public void setSequenceEditor(SequenceEditor editor) {
        sequenceEditor = editor;
    }

    public void focusCategory() {
        javax.swing.SwingUtilities.invokeLater(tabs::requestFocusInWindow);
    }

    private JPanel buttonRow() {
        JPanel panel = new JPanel(new MigLayout("insets 6 6 6 6, fillx", "[0,grow,fill][][][]", ""));
        JButton revertButton = new JButton("Revert All");
        revertButton.addActionListener(event -> discardConfigurationDraft());
        JButton saveButton = new JButton("Save All");
        saveButton.addActionListener(event -> saveAll());
        panel.add(feedback);
        panel.add(HelpSurfaces.button());
        panel.add(revertButton);
        panel.add(saveButton);
        Runnable updateAvailability = () -> {
            boolean dirty = hasConfigurationDraft();
            revertButton.setEnabled(dirty);
            saveButton.setEnabled(dirty);
            for (int index = 0; index < tabIds.size(); index++) {
                tabs.setTitleAt(index, titles.get(index) + (model.isDirty(tabIds.get(index)) ? " *" : ""));
            }
        };
        model.addDraftListener(updateAvailability);
        updateAvailability.run();
        return panel;
    }

    public boolean isDirty() {
        return hasConfigurationDraft() || sequenceEditor != null && sequenceEditor.hasDraft();
    }

    private boolean hasConfigurationDraft() {
        return tabIds.stream().anyMatch(model::isDirty);
    }

    public void discardDraft() {
        if (sequenceEditor != null) sequenceEditor.discardDraft();
        discardConfigurationDraft();
    }

    private void discardConfigurationDraft() {
        model.revertAll();
        setFeedback(" ");
    }

    public boolean canLeave() {
        if (!isDirty()) return true;
        if (confirmingLeave) return false;
        confirmingLeave = true;
        try {
            if (sequenceEditor != null && !sequenceEditor.canLeave()) {
                tabs.reveal(sequenceEditor.view());
                return false;
            }
            if (!hasConfigurationDraft()) return true;
            Object[] options = {"Save All", "Discard", "Stay"};
            int choice = ResizableOptionPane.showOptionDialog(this, "Save the changes to this editor before leaving?",
                    "Unsaved Changes", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE,
                    null, options, options[2]);
            if (choice == 0) return saveAll();
            if (choice == 1) {
                discardDraft();
                return true;
            }
            return false;
        } finally {
            confirmingLeave = false;
        }
    }

    private boolean saveAll() {
        setFeedback(" ");
        boolean saved = model.saveAll(context, (tab, message) -> {
            int index = tabIds.indexOf(tab);
            tabs.setSelectedIndex(index);
            String recovery = "Check the fields on the " + titles.get(index) + " tab and try again.";
            log.warn("Save configuration CONFIGURATION_DRAFT_INVALID {}", recovery);
            setFeedback(recovery);
            ResizableOptionPane.showMessageDialog(this, message + "\n" + recovery,
                    "Check Configuration", JOptionPane.WARNING_MESSAGE);
            tabs.getSelectedComponent().requestFocusInWindow();
        });
        if (saved) setFeedback("Saved");
        return saved;
    }

    private void setFeedback(String text) {
        feedback.setText(text);
        feedback.setToolTipText(text);
    }
}
