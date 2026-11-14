package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.util.function.Predicate;

/**
 * Overview and local display preference for the OpenSSH configuration source.
 */
public final class VirtualGroupOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public VirtualGroupOverviewPanel(String groupName, String sourceType, String sourceStatus,
                                     boolean firstAliasOnly, Predicate<Boolean> saveAliasView) {
        super(GuiLayouts.settingsForm());
        add(new JLabel("Virtual group"), "");
        add(new JLabel(groupName), "growx, wrap");
        add(new JLabel("Source"), "");
        add(new JLabel(sourceType), "growx, wrap");
        if (!sourceStatus.isBlank()) {
            add(new JLabel("Status"), "");
            add(new JLabel(sourceStatus), "growx, wrap");
        }
        add(new JLabel("Editability"), "");
        add(new JLabel("Connection fields are owned by the external source."), "growx, wrap");
        var aliasView = new JComboBox<>(new String[]{"Show all aliases", "Show first alias per Host entry"});
        var label = new JLabel("Aliases in the tree");
        label.setLabelFor(aliasView);
        int[] savedIndex = {firstAliasOnly ? 1 : 0};
        aliasView.setSelectedIndex(savedIndex[0]);
        aliasView.addActionListener(event -> {
            int selected = aliasView.getSelectedIndex();
            if (selected != savedIndex[0]) {
                if (saveAliasView.test(selected == 1)) {
                    savedIndex[0] = selected;
                } else {
                    aliasView.setSelectedIndex(savedIndex[0]);
                }
            }
        });
        add(label, "");
        add(aliasView, "growx, wrap");
        add(new JLabel("Find Saved Connections (Ctrl+Shift+P) searches all aliases."), "span, growx, wrap");
    }
}
