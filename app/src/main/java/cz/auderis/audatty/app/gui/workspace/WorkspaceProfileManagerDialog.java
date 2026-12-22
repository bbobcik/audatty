package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;

import javax.swing.DefaultListCellRenderer;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import java.awt.Dimension;
import java.util.Comparator;
import java.util.List;

public final class WorkspaceProfileManagerDialog {
    public enum Command { OPEN, RENAME, DELETE }
    public record Selection(Command command, WorkspaceProfile profile) { }

    private WorkspaceProfileManagerDialog() { }

    public static Selection show(JFrame owner, List<WorkspaceProfile> profiles, boolean manage) {
        var ordered = profiles.stream().sorted(Comparator.comparing(WorkspaceProfile::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WorkspaceProfile::id)).toArray(WorkspaceProfile[]::new);
        var list = new JList<>(ordered);
        list.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        list.setSelectedIndex(0);
        list.getAccessibleContext().setAccessibleName("Workspace profiles");
        var renderer = new DefaultListCellRenderer();
        renderer.putClientProperty("html.disable", true);
        list.setCellRenderer((rows, profile, index, selected, focus) ->
                renderer.getListCellRendererComponent(rows, profile.name(), index, selected, focus));
        var scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(400, 220));
        Object[] actions = manage ? new Object[]{"Open", "Rename…", "Delete…", "Close"} : new Object[]{"Open", "Cancel"};
        var pane = new JOptionPane(HelpSurfaces.withHelp(scroll, "workspace.manage"), JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, actions, actions[actions.length - 1]);
        JDialog dialog = ResizableOptionPane.createDialog(pane, owner, manage ? "Workspace Profiles" : "Open Workspace");
        try {
            dialog.setVisible(true);
            var selected = list.getSelectedValue();
            if (selected == null || !(pane.getValue() instanceof String action)) return null;
            return switch (action) {
                case "Open" -> new Selection(Command.OPEN, selected);
                case "Rename…" -> new Selection(Command.RENAME, selected);
                case "Delete…" -> new Selection(Command.DELETE, selected);
                default -> null;
            };
        } finally {
            dialog.dispose();
        }
    }
}
