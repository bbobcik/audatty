package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.ssh.SftpCopyPlan;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpLocation;
import cz.auderis.audatty.ssh.SftpTextPreview;
import cz.auderis.audatty.ssh.SftpTransferService;
import org.slf4j.Logger;

import javax.swing.*;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Font;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

/** Keeps one read-only view associated with the workspace that requested it. */
final class SftpFileViewer {
    final JButton cancelButton = new JButton("Cancel view");
    private final SftpWorkspace workspace;
    private final SftpTransferService service;
    private final ExecutorService worker;
    private final Logger log;
    private final Pending pending = new Pending();
    private Request request;
    private Future<?> fetch;
    private JDialog dialog;

    SftpFileViewer(SftpWorkspace workspace, SftpTransferService service, ExecutorService worker, Logger log) {
        this.workspace = workspace;
        this.service = service;
        this.worker = worker;
        this.log = log;
        cancelButton.setVisible(false);
        cancelButton.addActionListener(ignored -> {
            if (request != null) request.browser().status.setText("File view cancelled.");
            close();
        });
    }

    boolean canView(SftpBrowser browser) {
        var selection = browser.pane.selection();
        return browser.endpoint() instanceof SftpEndpoint.Remote && browser.current().isPresent() && selection.size() == 1
                && selection.getFirst().kind() == SftpFileEntry.Kind.REGULAR;
    }

    void view(SftpBrowser browser) {
        if (workspace.isClosed() || !canView(browser)) return;
        close();
        var listing = browser.current().orElseThrow();
        var entry = browser.pane.selection().getFirst();
        var available = browser.operationGuard();
        BooleanSupplier current = () -> available.getAsBoolean()
                && browser.current().filter(now -> now.generation() == listing.generation()).isPresent();
        var selection = new Request(browser, new SftpLocation(listing.path().endpoint(), entry.path()), entry, available, current);
        long sequence = pending.begin();
        request = selection;
        browser.status.setText("Reading remote text…");
        cancelButton.setVisible(true);
        fetch = worker.submit(() -> read(selection, sequence));
    }

    private void read(Request selection, long sequence) {
        SftpTextPreview.Result result;
        try {
            result = service.previewText(selection.file(), selection.entry(), selection.available());
        } catch (IOException | RuntimeException failure) {
            result = SftpTextPreview.Result.unavailable(SftpCopyPlan.Reason.UNAVAILABLE);
        }
        var received = result;
        SwingUtilities.invokeLater(() -> {
            if (!pending.accept(sequence, received)) return;
            refresh();
        });
    }

    void refresh() {
        var active = request;
        if (active == null) return;
        if (!active.current().getAsBoolean()) {
            close();
            return;
        }
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        var owner = workspace.owner();
        boolean foreground = workspace.component().isShowing() && owner != null && owner.isFocused()
                && focus != null && SwingUtilities.isDescendingFrom(focus, workspace.component()) && !workspace.interactionOpen();
        pending.takeIfForeground(foreground).ifPresent(result -> present(active, result));
    }

    private void present(Request selected, SftpTextPreview.Result result) {
        request = null;
        fetch = null;
        cancelButton.setVisible(false);
        if (result.reason() != null) {
            selected.browser().status.setText(advice(result.reason()));
            return;
        }
        selected.browser().status.setText("Remote text ready.");
        workspace.interact(() -> {
            show(selected, result.text());
            return null;
        });
    }

    private void show(Request selected, String contents) {
        var owner = workspace.owner();
        var viewer = new JDialog(owner, "View Remote File", Dialog.ModalityType.DOCUMENT_MODAL);
        dialog = viewer;
        viewer.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var text = text(contents);
        var parameters = ((SftpEndpoint.Remote) selected.file().endpoint()).parameters();
        String identity = parameters.username() + "@" + parameters.host() + ":" + parameters.port();
        var heading = new JTextField(identity + "  " + selected.file().path());
        heading.setEditable(false);
        heading.setCaretPosition(0);
        heading.getAccessibleContext().setAccessibleName("Remote endpoint and file path");
        var close = new JButton("Close");
        close.addActionListener(ignored -> viewer.dispose());
        var pane = new JPanel(new BorderLayout(0, 6));
        pane.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        pane.add(heading, BorderLayout.NORTH);
        pane.add(new JScrollPane(text), BorderLayout.CENTER);
        pane.add(close, BorderLayout.SOUTH);
        viewer.getRootPane().registerKeyboardAction(ignored -> viewer.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        viewer.setContentPane(pane);
        HelpSurfaces.attach(viewer, "files.view");
        viewer.pack();
        viewer.setLocationRelativeTo(owner);
        try {
            viewer.setVisible(true);
        } finally {
            text.setText("");
            dialog = null;
        }
    }

    static JTextArea text(String contents) {
        var viewer = new JTextArea(contents, 24, 84);
        viewer.setEditable(false);
        viewer.setFont(new Font(Font.MONOSPACED, Font.PLAIN, viewer.getFont().getSize()));
        viewer.setCaretPosition(0);
        viewer.getAccessibleContext().setAccessibleName("Read-only remote file");
        return viewer;
    }

    private String advice(SftpCopyPlan.Reason reason) {
        String message = switch (reason) {
            case FILE_TOO_LARGE -> "The file exceeds the 256 KiB preview limit. Select Local and use Copy to download it.";
            case BINARY_FILE -> "The file is not supported UTF-8 text. Select Local and use Copy to download it.";
            case SOURCE_CHANGED -> "The remote file or session changed. Refresh the directory and try View again.";
            case LINK_OR_SPECIAL -> "Select a regular remote file to view its text.";
            default -> "The file could not be read. Check the connection and permissions and try again.";
        };
        return OperationDiagnostics.report(log, "View SFTP file", "SFTP_VIEW_" + reason.name(), message);
    }

    void close() {
        pending.begin();
        request = null;
        if (fetch != null) fetch.cancel(true);
        fetch = null;
        cancelButton.setVisible(false);
        if (dialog != null) dialog.dispose();
    }

    static final class Pending {
        private long sequence;
        private SftpTextPreview.Result ready;

        long begin() {
            ready = null;
            return ++sequence;
        }

        boolean accept(long issued, SftpTextPreview.Result candidate) {
            if (issued != sequence) return false;
            ready = candidate;
            return true;
        }

        Optional<SftpTextPreview.Result> takeIfForeground(boolean foreground) {
            if (!foreground || ready == null) return Optional.empty();
            var result = ready;
            ready = null;
            return Optional.of(result);
        }
    }

    private record Request(SftpBrowser browser, SftpLocation file, SftpFileEntry entry,
                           BooleanSupplier available, BooleanSupplier current) {}
}
