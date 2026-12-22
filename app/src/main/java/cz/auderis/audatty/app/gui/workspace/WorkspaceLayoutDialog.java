package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceLayout;
import cz.auderis.audatty.app.launch.LaunchIntent;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import net.miginfocom.swing.MigLayout;

import javax.swing.JFrame;
import javax.swing.JCheckBox;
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
public final class WorkspaceLayoutDialog {
    public record ProposedSlot(String id, String sessionLabel, String role, String profileReference,
                        WindowPlacement detachedPlacement) { }
    public record NamedLayout(String name, WorkspaceLayout layout) { }
    public record PreparedProfile(NamedLayout named, boolean includeLayout) { }

    public enum SaveDecision { SAVE, NEW_NAME, CANCEL }

    private WorkspaceLayoutDialog() { }

    public static Optional<PreparedProfile> editProfile(JFrame owner, List<ProposedSlot> proposed, List<String> omitted,
                                                String mainId, UiLayoutSettings geometry) {
        var name = new JTextField(30);
        var nameLabel = new JLabel("Workspace name");
        var includeLayout = new JCheckBox("Include window arrangement", true);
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
            Object[] form = omissions == null ? new Object[]{nameLabel, name, includeLayout, scroll}
                    : new Object[]{nameLabel, name, includeLayout, scroll, omissions};
            if (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(form, "workspace.save"), "Save Workspace", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, options, options[1]) != 0) return Optional.empty();
            try {
                String title = name.getText().strip();
                if (!LaunchIntent.Workspace.validName(title)) throw new IllegalArgumentException("Enter a layout name from 1 to 64 characters.");
                var slots = new ArrayList<WorkspaceLayout.Slot>(proposed.size());
                String mainRole = null;
                for (int index = 0; index < proposed.size(); index++) {
                    var proposal = proposed.get(index);
                    var slot = new WorkspaceLayout.Slot(fields.get(index).getText().strip(), proposal.profileReference(),
                            proposal.detachedPlacement());
                    if (proposal.id().equals(mainId)) mainRole = slot.role();
                    slots.add(slot);
                }
                var named = new NamedLayout(title, new WorkspaceLayout(slots, mainRole, geometry.mainWindowPlacement(),
                        geometry.overviewWindowPlacement(), geometry.chromeVisibility(), geometry.chromeBeforeCompact(),
                        geometry.connectionManagerDividerLocation()));
                return Optional.of(new PreparedProfile(named, includeLayout.isSelected()));
            } catch (IllegalArgumentException rejected) {
                ResizableOptionPane.showMessageDialog(owner, rejected.getMessage(), "Check Workspace Layout", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    public static SaveDecision reviewProfile(JFrame owner, WorkspaceProfile profile, Optional<WorkspaceProfile> existing) {
        String preview = profile.name() + "\n\nIncluded sessions\n" + profileSummary(profile);
        if (existing.isPresent()) preview += "\n\nPreviously saved sessions\n" + profileSummary(existing.get());
        Object[] choices = existing.isPresent() ? new Object[]{"Replace", "Save With New Name…", "Cancel"}
                : new Object[]{"Save Workspace", "Cancel"};
        int result = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(textArea(preview, 12), "workspace.open"), "Review Workspace Profile",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[choices.length - 1]);
        if (result == 0) return SaveDecision.SAVE;
        return result == 1 && existing.isPresent() ? SaveDecision.NEW_NAME : SaveDecision.CANCEL;
    }

    public static boolean reviewRestore(JFrame owner, WorkspaceProfile profile) {
        Object[] options = {"Review Connections", "Cancel"};
        return ResizableOptionPane.showOptionDialog(owner, textArea(profile.name() + "\n\nSession roles\n"
                + profileSummary(profile), 12), "Restore Workspace Profile", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0;
    }

    private static String profileSummary(WorkspaceProfile profile) {
        var arrangement = profile.fallback();
        return profile.slots().stream().map(slot -> {
                    String entry = slot.role() + " · " + slot.reference();
                    if (arrangement == null) return entry;
                    var placement = arrangement.slots().get(slot.id());
                    if (placement != null && placement.detached() != null) return entry + " · Separate window";
                    return slot.id().equals(arrangement.mainSlot()) ? entry + " · Main window" : entry;
                })
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    public static void showRestoreResult(JFrame owner, List<String> outcomes) {
        ResizableOptionPane.showMessageDialog(owner, textArea(String.join("\n", outcomes), 12),
                "Workspace Restore Result", JOptionPane.INFORMATION_MESSAGE);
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
