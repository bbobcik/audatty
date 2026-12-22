package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.settings.inventory.FileInventoryException;
import cz.auderis.audatty.settings.inventory.FileInventoryReader;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.Action;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.concurrent.ExecutionException;
import java.util.function.BiPredicate;

@Slf4j
public final class FileInventoryPanel {
    private FileInventoryPanel() {}

    public static JPanel overview(FileInventorySources.View view, Action refresh, Action chooseFile) {
        var content = new JPanel(new MigLayout("insets 12, fillx", "[grow,fill]", ""));
        content.add(new JLabel("File inventory"), "wrap");
        content.add(details(view), "wrap");
        content.add(new JButton(refresh), "split 2, left");
        content.add(new JButton(chooseFile), "left");
        return content;
    }

    public static void chooseFile(JFrame owner, String initialPath, BiPredicate<JDialog, Path> save) {
        var dialog = new JDialog(owner, "Choose File Inventory", true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        var form = new JPanel(new MigLayout("insets 10, fillx", "[0,grow,fill][]", ""));
        var path = new JTextField(initialPath, 46);
        var label = new JLabel("Absolute path to the inventory JSON file");
        label.setLabelFor(path);
        var browse = new JButton("Browse…");
        var status = new JTextArea(2, 42);
        status.setEditable(false);
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        status.setOpaque(false);
        status.getAccessibleContext().setAccessibleName("Inventory file status");
        var accept = new JButton("OK");
        var cancel = new JButton("Cancel");
        browse.addActionListener(event -> {
            var chooser = new ResizableFileChooser();
            if (chooser.showOpenDialog(dialog) == JFileChooser.APPROVE_OPTION) path.setText(chooser.getSelectedFile().getAbsolutePath());
        });
        cancel.addActionListener(event -> dialog.dispose());
        accept.addActionListener(event -> {
            final Path candidate;
            try {
                candidate = Path.of(path.getText().strip());
                if (!candidate.isAbsolute()) throw new IllegalArgumentException();
            } catch (IllegalArgumentException rejected) {
                status.setText(OperationDiagnostics.report(log, "Choose inventory file", "INVALID_FILE_INVENTORY_LOCATION",
                        "Enter an absolute path or choose a file using Browse."));
                path.requestFocusInWindow();
                return;
            }
            accept.setEnabled(false);
            path.setEnabled(false);
            browse.setEnabled(false);
            status.setText("Checking the inventory file…");
            var check = new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    if (!Files.isRegularFile(candidate)) throw new java.nio.file.NoSuchFileException(candidate.toString());
                    new FileInventoryReader().read(candidate, Instant.EPOCH);
                    return null;
                }

                @Override protected void done() {
                    if (!dialog.isShowing()) return;
                    try {
                        get();
                        status.setText("");
                        if (save.test(dialog, candidate)) dialog.dispose();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        status.setText(OperationDiagnostics.report(log, "Choose inventory file", "CHECK_INTERRUPTED",
                                "Check the file again, or choose another inventory file."));
                    } catch (ExecutionException rejected) {
                        status.setText(OperationDiagnostics.report(log, "Choose inventory file", "INVENTORY_FILE_UNREADABLE",
                                "Use Browse to choose a readable Audatty inventory JSON file, then try again."));
                    } finally {
                        accept.setEnabled(true);
                        path.setEnabled(true);
                        browse.setEnabled(true);
                    }
                }
            };
            dialog.addWindowListener(new WindowAdapter() {
                @Override public void windowClosed(WindowEvent event) { check.cancel(true); }
            });
            check.execute();
        });
        var root = dialog.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        root.getActionMap().put("cancel", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { dialog.dispose(); }
        });
        root.setDefaultButton(accept);
        form.add(label, "span, wrap");
        form.add(path, "growx");
        form.add(browse, "wrap");
        form.add(status, "span, growx, wrap");
        form.add(accept, "span, split 2, right");
        form.add(cancel);
        dialog.setContentPane(form);
        HelpSurfaces.attach(dialog, "connection.file-inventory");
        dialog.setResizable(true);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
    }

    public static JTextArea details(FileInventorySources.View view) {
        var lines = new ArrayList<String>();
        lines.add(switch (view.state()) {
            case FRESH -> "Current";
            case REFRESHING -> "Refreshing. Wait for the current file before opening a profile.";
            case STALE -> "Stale. Cached profiles are available for browsing. Restore the file and refresh before connecting.";
            case UNAVAILABLE -> "Unavailable. Choose a readable file and refresh.";
        });
        view.snapshot().ifPresent(snapshot -> {
            var formatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault());
            lines.add("Last successful read: " + formatter.format(snapshot.loadedAt()));
            lines.add("Profiles: " + snapshot.profiles().size());
        });
        view.sourceFailure().map(FileInventoryException::getMessage).ifPresent(lines::add);
        view.cacheFailure().map(FileInventoryException::getMessage).ifPresent(lines::add);
        view.metadataWarning().ifPresent(lines::add);
        var text = new JTextArea(String.join("\n", lines), Math.clamp(lines.size() + 1, 4, 12), 44);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        return text;
    }
}
