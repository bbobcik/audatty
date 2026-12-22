package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpFileOperation;
import cz.auderis.audatty.ssh.SftpTransferService;
import org.slf4j.Logger;

import javax.swing.*;
import java.awt.Dimension;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;

import static cz.auderis.audatty.ssh.SftpFileOperation.Kind.*;

/** Runs reviewed file changes against a captured remote browser target. */
final class SftpFileActions {
    private final SftpWorkspace workspace;
    private final SftpTransferService service;
    private final ExecutorService worker;
    private final Logger log;
    private final SftpFileViewer viewer;
    private final SftpCompletionNotice notices;
    private boolean busy;

    SftpFileActions(SftpWorkspace workspace, SftpTransferService service, ExecutorService worker, Logger log,
                    SftpFileViewer viewer, SftpCompletionNotice notices) {
        this.workspace = workspace;
        this.service = service;
        this.worker = worker;
        this.log = log;
        this.viewer = viewer;
        this.notices = notices;
    }

    boolean busy() { return busy; }

    static boolean available(boolean remote, int count, SftpFileOperation.Kind kind) {
        if (!remote) return false;
        return switch (kind) {
            case CREATE_DIRECTORY -> true;
            case RENAME -> count == 1;
            case MOVE, DELETE -> count > 0;
        };
    }

    void showMenu(SftpBrowser browser) {
        var popup = new JPopupMenu();
        var view = new JMenuItem("View");
        view.setEnabled(viewer.canView(browser));
        view.addActionListener(ignored -> viewer.view(browser));
        popup.add(view);
        int selected = browser.pane.selection().size();
        for (var kind : SftpFileOperation.Kind.values()) {
            var item = new JMenuItem(label(kind) + "…");
            item.setEnabled(!busy && available(browser.current().isPresent() && browser.endpoint() instanceof SftpEndpoint.Remote,
                    selected, kind));
            item.addActionListener(ignored -> invoke(browser, kind));
            popup.add(item);
        }
        popup.show(browser.fileActions, 0, browser.fileActions.getHeight());
    }

    void invoke(SftpBrowser browser, SftpFileOperation.Kind kind) {
        if (busy || workspace.isClosed()) return;
        var listing = browser.current().orElse(null);
        var selection = browser.pane.selection();
        if (listing == null || !available(listing.path().endpoint() instanceof SftpEndpoint.Remote, selection.size(), kind)) return;
        var available = browser.operationGuard();
        BooleanSupplier reviewCurrent = () -> available.getAsBoolean()
                && browser.current().filter(current -> current.generation() == listing.generation()).isPresent()
                && browser.pane.selection().equals(selection);
        var input = workspace.interact(() -> input(browser, kind, selection));
        if (input == null || !reviewCurrent.getAsBoolean()) return;
        var request = new SftpFileOperation.Request(kind, listing.path(),
                kind == CREATE_DIRECTORY ? List.of() : selection, input.argument(), input.recursive());
        busy = true;
        browser.status.setText("Preparing file operation…");
        worker.submit(() -> prepare(browser, request, reviewCurrent, available));
    }

    private void prepare(SftpBrowser browser, SftpFileOperation.Request request,
                         BooleanSupplier reviewCurrent, BooleanSupplier available) {
        try {
            var plan = service.prepareFileOperation(request, available);
            SwingUtilities.invokeLater(() -> review(browser, plan, reviewCurrent, available));
        } catch (IOException | RuntimeException failure) {
            failed(browser, "Prepare SFTP file operation", failure);
        }
    }

    private void review(SftpBrowser browser, SftpFileOperation.Plan plan, BooleanSupplier current, BooleanSupplier available) {
        if (!current.getAsBoolean()) {
            busy = false;
            if (!workspace.isClosed()) browser.status.setText(diagnostic("Review SFTP file operation", SftpFileOperation.Reason.STALE));
            return;
        }
        var confirmation = workspace.interact(() -> confirm(browser, plan));
        if (!confirmation || !current.getAsBoolean()) {
            busy = false;
            if (!workspace.isClosed()) browser.status.setText(confirmation
                    ? diagnostic("Review SFTP file operation", SftpFileOperation.Reason.STALE) : "File operation cancelled.");
            return;
        }
        browser.status.setText("Applying reviewed file operation…");
        var directory = browser.current().orElseThrow().path();
        worker.submit(() -> execute(browser, plan, directory, available));
    }

    private void execute(SftpBrowser browser, SftpFileOperation.Plan plan, cz.auderis.audatty.ssh.SftpLocation directory,
                         BooleanSupplier available) {
        var ticket = notices.started(SftpCompletionNotice.Operation.valueOf(plan.kind().name()));
        try {
            var result = service.performFileOperation(plan, available);
            long finishedAt = notices.time();
            SwingUtilities.invokeLater(() -> showResult(browser, result, directory));
            int complete = result.completed();
            int remaining = result.items().size() - complete;
            ticket.finishAt(finishedAt, SftpCompletionNotice.outcome(complete, remaining, workspace.isClosed()), complete, remaining);
        } catch (IOException | RuntimeException failure) {
            long finishedAt = notices.time();
            failed(browser, "Apply SFTP file operation", failure);
            int remaining = plan.items().size();
            ticket.finishAt(finishedAt, SftpCompletionNotice.outcome(0, remaining, workspace.isClosed()), 0, remaining);
        }
    }

    private void showResult(SftpBrowser browser, SftpFileOperation.Result result, cz.auderis.audatty.ssh.SftpLocation directory) {
        busy = false;
        var reason = result.items().stream().map(SftpFileOperation.ItemResult::reason).filter(java.util.Objects::nonNull).findFirst();
        String recovery = reason.map(value -> diagnostic("Apply SFTP file operation", value)).orElse("");
        if (workspace.isClosed()) return;
        boolean sameDirectory = browser.current().filter(current -> current.path().equals(directory)).isPresent();
        if (sameDirectory) browser.load();
        String summary = result.completed() + " of " + result.items().size() + " reviewed changes completed.";
        if (!recovery.isEmpty()) {
            var text = new StringBuilder(summary).append('\n').append(recovery).append("\n\n");
            for (var item : result.items()) text.append(item.status()).append("   ").append(path(item.item())).append('\n');
            workspace.showFileOperationResult(summary + " " + recovery, text.toString());
        } else {
            workspace.showFileOperationResult(summary, null);
        }
    }

    private void failed(SftpBrowser browser, String operation, Throwable failure) {
        String message = failure instanceof SftpFileOperation.Failure typed ? diagnostic(operation, typed.reason())
                : OperationDiagnostics.forFailure(log, operation, failure,
                "Check the selected endpoint and permissions. Refresh the directory before trying again.");
        SwingUtilities.invokeLater(() -> {
            busy = false;
            if (!workspace.isClosed()) browser.status.setText(message);
        });
    }

    private String diagnostic(String operation, SftpFileOperation.Reason reason) {
        String recovery = switch (reason) {
            case STALE -> "The selection or session changed. Refresh the directory and review the operation again.";
            case INVALID_SELECTION -> "Select entries from the current remote directory and try again.";
            case INVALID_DESTINATION -> "Choose a valid name or destination directory on this endpoint.";
            case DESTINATION_EXISTS -> "The destination already exists. Choose a different name or directory.";
            case RECURSIVE_REVIEW_REQUIRED -> "Select recursive review to delete the contents of a populated directory.";
            case DIRECTORY_CHANGED -> "The directory contents changed. Refresh and review the operation again.";
            case RENAME_UNAVAILABLE -> "The server cannot rename without a replace request. Choose another workflow.";
            case SERVER_REJECTED -> "The server rejected the change. Check remote permissions and refresh.";
            case UNAVAILABLE -> "The endpoint or directory is unavailable. Reconnect or refresh and try again.";
            case UNCONFIRMED -> "The server did not confirm the change. Refresh the directory before trying again.";
        };
        return OperationDiagnostics.report(log, operation, "SFTP_FILE_" + reason.name(), recovery);
    }

    private static Input input(SftpBrowser browser, SftpFileOperation.Kind kind, List<SftpFileEntry> selection) {
        if (kind == DELETE) {
            var recursive = new JCheckBox("Review and delete contents of selected directories");
            recursive.setEnabled(selection.stream().anyMatch(SftpFileEntry::directory));
            return ResizableOptionPane.confirm(browser.owner(), recursive, "Prepare SFTP Delete",
                    "Continue", JOptionPane.QUESTION_MESSAGE) ? new Input(null, recursive.isSelected()) : null;
        }
        String prompt = kind == MOVE ? "Destination directory on this endpoint" : "New name";
        String text = ResizableOptionPane.showInputDialog(browser.owner(), prompt, label(kind), JOptionPane.PLAIN_MESSAGE);
        return text == null ? null : new Input(text, false);
    }

    private static boolean confirm(SftpBrowser browser, SftpFileOperation.Plan plan) {
        var parameters = plan.endpoint().parameters();
        var text = new StringBuilder(parameters.username()).append('@').append(parameters.host()).append(':')
                .append(parameters.port()).append("\n\n");
        for (var item : plan.items()) text.append(path(item)).append('\n');
        var display = details(text.toString());
        int options = plan.kind() == DELETE ? JOptionPane.WARNING_MESSAGE : JOptionPane.QUESTION_MESSAGE;
        Object[] choices = {label(plan.kind()), "Cancel"};
        return ResizableOptionPane.showOptionDialog(browser.owner(), HelpSurfaces.withHelp(display, "files.actions"), "Review SFTP " + label(plan.kind()),
                JOptionPane.DEFAULT_OPTION, options, null, choices, choices[1]) == 0;
    }

    static JScrollPane details(String text) {
        var view = new JTextArea(text, 14, 62);
        view.setEditable(false);
        view.setCaretPosition(0);
        var scroll = new JScrollPane(view);
        scroll.setPreferredSize(new Dimension(560, 260));
        return scroll;
    }

    private static String path(SftpFileOperation.Item item) {
        if (item.source() == null) return displayPath(item.destination());
        if (item.destination() == null) return displayPath(item.source());
        return displayPath(item.source()) + " → " + displayPath(item.destination());
    }

    private static String displayPath(String path) {
        return path.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static String label(SftpFileOperation.Kind kind) {
        return switch (kind) {
            case CREATE_DIRECTORY -> "New folder";
            case RENAME -> "Rename";
            case MOVE -> "Move";
            case DELETE -> "Delete";
        };
    }

    private record Input(String argument, boolean recursive) {}
}
