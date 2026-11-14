package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import net.miginfocom.swing.MigLayout;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Names session roles and reviews the metadata saved or applied to a workspace. */
final class WorkspaceLayoutDialog {
    record ProposedSlot(String id, String sessionLabel, String role, String profileReference,
                        WindowPlacement detachedPlacement) { }
    record NamedLayout(String name, WorkspaceLayout layout) { }

    enum SaveDecision { SAVE, NEW_NAME, CANCEL }

    private WorkspaceLayoutDialog() { }

    static Optional<NamedLayout> edit(JFrame owner, List<ProposedSlot> proposed, List<String> omitted,
                                      String mainId, UiLayoutSettings geometry) {
        var name = new JTextField(30);
        var nameLabel = new JLabel("Layout name");
        nameLabel.setLabelFor(name);
        var fields = new ArrayList<JTextField>();
        var rows = new JPanel(new MigLayout("insets 4, fillx", "[0,grow,fill][0,grow,fill]", ""));
        rows.add(new JLabel("Session"));
        rows.add(new JLabel("Role"), "wrap");
        for (var proposal : proposed) {
            var text = new JTextField(proposal.role(), 18);
            var label = new JLabel(proposal.sessionLabel() + (proposal.detachedPlacement() == null ? "" : " · Separate window"));
            label.putClientProperty("html.disable", true);
            label.setLabelFor(text);
            label.setToolTipText(proposal.profileReference());
            rows.add(label);
            rows.add(text, "growx, wrap");
            fields.add(text);
        }
        var scroll = new JScrollPane(rows);
        scroll.setPreferredSize(new java.awt.Dimension(560, Math.min(330, Math.max(120, proposed.size() * 32 + 28))));
        var omissions = omitted.isEmpty() ? null : textArea("Omitted sessions\n" + String.join("\n", omitted), 4);
        Object[] options = {"Review", "Cancel"};
        while (true) {
            Object[] form = omissions == null ? new Object[]{nameLabel, name, scroll}
                    : new Object[]{nameLabel, name, scroll, omissions};
            if (ResizableOptionPane.showOptionDialog(owner, form, "Save Workspace Layout", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, options, options[1]) != 0) return Optional.empty();
            try {
                String title = name.getText().strip();
                if (!WorkspaceBookmarks.validName(title)) throw new IllegalArgumentException("Enter a layout name from 1 to 64 characters.");
                var slots = new ArrayList<WorkspaceLayout.Slot>(proposed.size());
                String mainRole = null;
                for (int index = 0; index < proposed.size(); index++) {
                    var proposal = proposed.get(index);
                    var slot = new WorkspaceLayout.Slot(fields.get(index).getText().strip(), proposal.profileReference(),
                            proposal.detachedPlacement());
                    if (proposal.id().equals(mainId)) mainRole = slot.role();
                    slots.add(slot);
                }
                return Optional.of(new NamedLayout(title, new WorkspaceLayout(slots, mainRole, geometry.mainWindowPlacement(),
                        geometry.overviewWindowPlacement(), geometry.chromeVisibility(), geometry.chromeBeforeCompact(),
                        geometry.connectionManagerDividerLocation())));
            } catch (IllegalArgumentException rejected) {
                ResizableOptionPane.showMessageDialog(owner, rejected.getMessage(), "Check Workspace Layout", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    static SaveDecision reviewSave(JFrame owner, NamedLayout candidate, Optional<WorkspaceLayout> existing) {
        String preview = candidate.name() + "\n\nNew session roles\n" + summary(candidate.layout());
        if (existing.isPresent()) preview += "\n\nPreviously saved roles\n" + summary(existing.get());
        Object[] options = existing.isPresent() ? new Object[]{"Replace", "Save With New Name…", "Cancel"}
                : new Object[]{"Save Layout", "Cancel"};
        int result = ResizableOptionPane.showOptionDialog(owner, textArea(preview, 12), "Review Workspace Layout",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[options.length - 1]);
        if (result == 0) return SaveDecision.SAVE;
        return result == 1 && existing.isPresent() ? SaveDecision.NEW_NAME : SaveDecision.CANCEL;
    }

    static boolean reviewRestore(JFrame owner, String name, WorkspaceLayout layout) {
        Object[] options = {"Review Connections", "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, textArea(name + "\n\nSession roles\n" + summary(layout), 12),
                "Restore Workspace Layout", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, options, options[1]) == 0;
    }

    static void showRestoreResult(JFrame owner, List<String> outcomes) {
        ResizableOptionPane.showMessageDialog(owner, textArea(String.join("\n", outcomes), 12),
                "Workspace Restore Result", JOptionPane.INFORMATION_MESSAGE);
    }

    private static String summary(WorkspaceLayout layout) {
        return layout.slots().stream().map(slot -> slot.role() + " · " + slot.profileReference()
                        + (slot.detachedPlacement() != null ? " · Separate window"
                        : slot.role().equals(layout.mainRole()) ? " · Main window" : ""))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static JScrollPane textArea(String text, int rows) {
        var area = new JTextArea(text, rows, 52);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        return new JScrollPane(area);
    }
}
