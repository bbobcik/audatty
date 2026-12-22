package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InventoryFacet;
import cz.auderis.audatty.settings.inventory.FileInventoryException;
import cz.auderis.audatty.settings.inventory.FileInventoryWriter;
import cz.auderis.audatty.settings.inventory.SavedProfileExport;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/** Lets the operator tick saved profiles and write them as an inventory file. */
@Slf4j
public final class InventoryExportDialog {
    private static final String TITLE = "Export Profiles";
    private static final String OPERATION = "Export file inventory";
    private static final int LISTED_NAMES = 10;

    private InventoryExportDialog() {}

    public static void show(JFrame owner, ConnectionGroup root, Set<String> preselected,
                            Function<String, InventoryFacet.Environment> environment) {
        var rows = ProfileChecklist.tree(root);
        var ticked = new LinkedHashSet<>(preselected);
        ticked.retainAll(ProfileChecklist.profileIds(rows));
        var dialog = new JDialog(owner, TITLE, true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var tree = new JTree(rows);
        var label = new JLabel("Tick the profiles to export. A tick on a group covers everything in it.");
        label.setLabelFor(tree);
        var accounts = new JCheckBox("Include account names", true);
        var status = new JTextArea(3, 44);
        status.setEditable(false);
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        status.setOpaque(false);
        status.getAccessibleContext().setAccessibleName("Export status");
        var export = new JButton("Export…");
        var cancel = new JButton("Cancel");
        Runnable ticks = () -> {
            export.setEnabled(!ticked.isEmpty());
            status.setText("Profiles ticked: " + ticked.size());
        };
        configure(tree, ticked, ticks);
        cancel.addActionListener(event -> dialog.dispose());
        export.addActionListener(event -> {
            var destination = chooseDestination(dialog);
            if (destination == null) return;
            var selection = Set.copyOf(ticked);
            boolean includeAccounts = accounts.isSelected();
            export.setEnabled(false);
            tree.setEnabled(false);
            accounts.setEnabled(false);
            status.setText("Writing the inventory file…");
            var prepared = new AtomicReference<SavedProfileExport>();
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    prepared.set(SavedProfileExport.of(root, selection, includeAccounts, environment));
                    new FileInventoryWriter().write(destination, prepared.get());
                    log.info("Inventory export completed profiles={}", prepared.get().profiles().size());
                    return null;
                }

                @Override protected void done() {
                    try {
                        get();
                        if (!dialog.isShowing()) return;
                        ResizableOptionPane.showMessageDialog(dialog, "Profiles exported: " + prepared.get().profiles().size()
                                + "\nFile: " + destination, TITLE, JOptionPane.INFORMATION_MESSAGE);
                        dialog.dispose();
                        return;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        status.setText(OperationDiagnostics.report(log, OPERATION, "EXPORT_INTERRUPTED",
                                "Export the profiles again."));
                    } catch (ExecutionException failure) {
                        String message = describe(failure.getCause(), prepared.get());
                        status.setText(message);
                        status.setCaretPosition(0);
                        if (!dialog.isShowing()) {
                            ResizableOptionPane.showMessageDialog(owner, message, TITLE, JOptionPane.WARNING_MESSAGE);
                        }
                    }
                    export.setEnabled(true);
                    tree.setEnabled(true);
                    accounts.setEnabled(true);
                }
            }.execute();
        });

        var form = new JPanel(new MigLayout("insets 10, fill", "[grow,fill]", "[][grow,fill][][]"));
        form.add(label, "wrap");
        var scroll = new JScrollPane(tree);
        form.add(scroll, "h 280::, wrap");
        form.add(accounts, "wrap");
        form.add(new JScrollPane(status), "h 60::, wrap");
        form.add(export, "split 2, right, growx 0");
        form.add(cancel, "growx 0");
        var pane = dialog.getRootPane();
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        pane.getActionMap().put("cancel", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { dialog.dispose(); }
        });
        pane.setDefaultButton(export);
        ticks.run();
        dialog.setContentPane(form);
        HelpSurfaces.attach(dialog, "connection.file-inventory");
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    /** A tree keeps each row's width until told that the row changed, which would cut off a longer label. */
    private static void relabel(JTree tree) {
        var model = (DefaultTreeModel) tree.getModel();
        var nodes = ((DefaultMutableTreeNode) model.getRoot()).depthFirstEnumeration();
        while (nodes.hasMoreElements()) {
            model.nodeChanged((DefaultMutableTreeNode) nodes.nextElement());
        }
    }

    static void configure(JTree tree, Set<String> ticked, Runnable changed) {
        tree.getAccessibleContext().setAccessibleName("Profiles to export");
        for (int row = 0; row < tree.getRowCount(); row++) {
            tree.expandRow(row);
        }
        var box = new JCheckBox();
        tree.setCellRenderer((source, value, selected, expanded, leaf, row, focused) -> {
            var node = (DefaultMutableTreeNode) value;
            var ids = ProfileChecklist.profileIds(node);
            long count = ids.stream().filter(ticked::contains).count();
            boolean partly = count > 0 && count < ids.size();
            box.setText(node.getUserObject() + (partly ? " (" + count + " of " + ids.size() + ")" : ""));
            box.setSelected(count > 0 && count == ids.size());
            box.setEnabled(source.isEnabled());
            box.setOpaque(selected);
            box.setBackground(UIManager.getColor(selected ? "Tree.selectionBackground" : "Tree.textBackground"));
            box.setForeground(UIManager.getColor(selected ? "Tree.selectionForeground" : "Tree.textForeground"));
            return box;
        });
        Function<TreePath[], Boolean> toggle = paths -> {
            if (!tree.isEnabled() || paths == null) return false;
            for (var path : paths) {
                ProfileChecklist.toggle((DefaultMutableTreeNode) path.getLastPathComponent(), ticked);
            }
            relabel(tree);
            changed.run();
            return true;
        };
        tree.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                var path = tree.getPathForLocation(event.getX(), event.getY());
                if (path != null && event.getButton() == MouseEvent.BUTTON1) toggle.apply(new TreePath[] {path});
            }
        });
        tree.setToggleClickCount(0);
        tree.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "tick");
        tree.getActionMap().put("tick", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { toggle.apply(tree.getSelectionPaths()); }
        });
    }

    /** Returns null when the operator does not confirm a destination. */
    private static Path chooseDestination(JDialog dialog) {
        var chooser = new ResizableFileChooser();
        chooser.setDialogTitle(TITLE);
        chooser.setSelectedFile(new File("inventory.json"));
        if (chooser.showSaveDialog(dialog) != JFileChooser.APPROVE_OPTION) return null;
        Path chosen = chooser.getSelectedFile().toPath().toAbsolutePath();
        String name = chosen.getFileName().toString();
        Path destination = name.contains(".") ? chosen : chosen.resolveSibling(name + ".json");
        if (Files.exists(destination) && !ResizableOptionPane.confirm(dialog,
                destination.getFileName() + " already exists. Replace it?", TITLE, "Replace", JOptionPane.WARNING_MESSAGE)) {
            return null;
        }
        return destination;
    }

    /** Logs the safe reason and adds the names of unusable profiles to the message shown only on screen. */
    private static String describe(Throwable failure, SavedProfileExport export) {
        if (!(failure instanceof FileInventoryException inventory)) {
            return OperationDiagnostics.report(log, OPERATION, "EXPORT_FAILED",
                    "The profiles could not be exported. Export again, and check the application log if it fails.");
        }
        String message = OperationDiagnostics.report(log, OPERATION, inventory.reason().name(), inventory.getMessage());
        if (inventory.reason() != FileInventoryException.Reason.EXPORT_INVALID_PROFILE) {
            return message;
        }
        var names = export.rejected();
        String more = names.size() > LISTED_NAMES ? "\nAnd " + (names.size() - LISTED_NAMES) + " more." : "";
        return message + "\n" + String.join("\n", names.subList(0, Math.min(names.size(), LISTED_NAMES))) + more;
    }
}
