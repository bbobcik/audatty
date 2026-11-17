package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.ssh.*;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.Timer;
import javax.swing.event.ListSelectionEvent;
import java.awt.Dimension;
import java.awt.event.*;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.*;

@Slf4j
final class SftpTransferDialog {
    private static final String LOCAL = "Local";
    private final SftpTransferService transferService;
    private final Consumer<SftpTransferActivity> activityConsumer;
    private final ExecutorService worker = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
            .name("audatty-sftp-ui-", 0).factory());
    private SftpTransferHandle activeTransfer;
    private Timer repaintProgress;
    private Runnable updateActions = () -> {};
    private boolean closed;

    SftpTransferDialog(SftpTransferService transferService, Consumer<SftpTransferActivity> activityConsumer) {
        this.transferService = transferService;
        this.activityConsumer = activityConsumer == null ? ignored -> {} : activityConsumer;
    }

    void show(JFrame owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
              Supplier<Optional<SessionCurrentDirectory>> directory) {
        show(owner, parameters, initial, directory, null, List::of);
    }

    void show(JFrame owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
              Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
              Supplier<List<SftpSessionTarget>> availableSessions) {
        var dialog = new JDialog(owner, "SFTP Transfer", false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        String identity = source == null ? parameters.username() + "@" + parameters.host() + ":" + parameters.port()
                : source.label();
        var left = new Browser(dialog, identity, new SftpEndpoint.Remote(parameters),
                source == null ? () -> true : source.current(), directory, initial.map(SessionCurrentDirectory::path).orElse("."));
        var right = new Browser(dialog, LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty, localStart());
        var rightPicker = new JComboBox<RightChoice>();
        rightPicker.setPrototypeDisplayValue(new RightChoice("sample", "Example profile #10 · user@host", null));
        var drop = new JLabel("Drop here to download (no overwrite)", JLabel.CENTER);
        drop.setBorder(BorderFactory.createEtchedBorder());
        var download = new JButton("Download");
        var upload = new JButton("Upload");
        var overwrite = new JCheckBox("Overwrite");
        var cancel = new JButton("Cancel");
        var status = statusLabel();
        var progress = new JProgressBar(0, 100);
        var controls = new TransferControls(status, progress, cancel, download, upload);
        cancel.setEnabled(false);

        var leftPanel = left.pane.panel(identityLabel(identity), "Left", left.path, left.refresh, left.up, left.open,
                left.terminalDirectory, left.status, download);
        var rightPanel = right.pane.panel(source == null ? identityLabel(LOCAL) : rightPicker, "Right",
                right.path, right.refresh, right.up, right.open, right.terminalDirectory, right.status, upload, overwrite, drop);

        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        split.setResizeWeight(0.5);
        var content = new JPanel(new MigLayout("insets 12, fill", "[grow,fill]", "[][grow,fill][]"));
        content.add(new ConnectionInfoPanel(parameters), "growx, wrap");
        content.add(split, "wrap");
        var footer = new JPanel(new MigLayout("insets 0, fillx", "[grow,fill][][]", "[]"));
        footer.add(status, "wmin 0");
        footer.add(progress);
        footer.add(cancel);
        content.add(footer, "growx");
        dialog.setContentPane(content);
        content.setPreferredSize(new Dimension(1050, 650));
        dialog.pack();
        dialog.setLocationRelativeTo(owner);

        updateActions = () -> {
            left.updateActions();
            right.updateActions();
            boolean idle = !closed && activeTransfer == null && !cancel.isEnabled();
            boolean ready = idle && left.current().isPresent() && right.current().isPresent()
                    && right.endpoint instanceof SftpEndpoint.Local;
            download.setEnabled(ready && singleRegular(left).isPresent());
            upload.setEnabled(ready && singleRegular(right).isPresent());
            overwrite.setEnabled(idle && right.endpoint instanceof SftpEndpoint.Local);
        };
        Consumer<ListSelectionEvent> selectionChanged = ignored -> updateActions.run();
        left.pane.files().getSelectionModel().addListSelectionListener(selectionChanged::accept);
        right.pane.files().getSelectionModel().addListSelectionListener(selectionChanged::accept);
        var picker = new SessionPicker(rightPicker, right, availableSessions, source);
        var sessionTimer = new Timer(250, ignored -> {
            left.refreshAvailability();
            right.refreshAvailability();
            picker.refresh();
            updateActions.run();
        });
        picker.refresh();
        Function<Boolean, Optional<TransferRequest>> downloadRequest = replace -> {
            if (!download.isEnabled()) return Optional.empty();
            return singleRegular(left).flatMap(file -> legacyRequest(left, right, file.name(), file.path(), replace));
        };
        Consumer<TransferRequest> downloadFile = request -> startTransfer(controls,
                SftpTransferActivity.started("DOWNLOAD", request.overwrite()), "Downloading…", right::load,
                listener -> transferService.download(parameters, request.remoteFile(), request.localDirectory(),
                        request.fileName(), request.overwrite(), listener));
        download.addActionListener(ignored -> downloadRequest.apply(overwrite.isSelected()).ifPresent(request -> {
            if (confirmOverwrite(dialog, request.overwrite(), request.remoteFile(), request.localFile().toString())
                    && downloadRequest.apply(request.overwrite()).filter(request::equals).isPresent()) {
                downloadFile.accept(request);
            }
        }));
        new SftpDownloadDrag<>(left.pane.files(), drop, () -> downloadRequest.apply(false), downloadFile);
        left.pane.files().setDragEnabled(true);
        upload.addActionListener(ignored -> {
            if (!upload.isEnabled()) return;
            var file = singleRegular(right).orElseThrow();
            var remote = left.current().orElseThrow().path().path();
            legacyRequest(left, right, file.name(), child(remote, file.name()), overwrite.isSelected()).ifPresent(request -> {
                if (confirmOverwrite(dialog, request.overwrite(), request.localFile().toString(), request.remoteFile())
                        && left.pane.isCurrent(request.remoteGeneration()) && right.pane.isCurrent(request.localGeneration())
                        && left.isAvailable() && right.isAvailable()) {
                    startTransfer(controls, SftpTransferActivity.started("UPLOAD", request.overwrite()), "Uploading…",
                            left::load, listener -> transferService.upload(parameters, request.localFile(), request.remoteFile(),
                                    request.overwrite(), listener));
                }
            });
        });
        cancel.addActionListener(ignored -> {
            if (activeTransfer != null) {
                activeTransfer.cancel();
                cancel.setEnabled(false);
                status.setText("Cancelling transfer…");
            }
        });
        dialog.getRootPane().registerKeyboardAction(ignored -> {
            if (activeTransfer == null) dialog.dispose();
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                if (initial.isPresent() && directory.get().filter(initial.get()::equals).isEmpty()) left.path.setText(".");
                left.load();
                right.load();
                sessionTimer.start();
            }

            @Override public void windowClosing(WindowEvent event) { close(); }

            @Override public void windowClosed(WindowEvent event) {
                sessionTimer.stop();
                close();
            }
        });
        updateActions.run();
        dialog.setVisible(true);
    }

    private static String localStart() { return Path.of(".").toAbsolutePath().normalize().toString(); }

    private static JLabel identityLabel(String value) {
        var label = new JLabel(value);
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static Optional<SftpFileEntry> singleRegular(Browser browser) {
        var selection = browser.pane.selection();
        return selection.size() == 1 && selection.getFirst().kind() == SftpFileEntry.Kind.REGULAR
                ? Optional.of(selection.getFirst()) : Optional.empty();
    }

    private static Optional<TransferRequest> legacyRequest(Browser left, Browser right, String fileName,
                                                          String remoteFile, boolean replace) {
        return left.current().flatMap(remote -> right.current().map(local ->
                new TransferRequest(Path.of(local.path().path()), fileName, remoteFile, replace,
                        local.generation(), remote.generation())));
    }

    private final class Browser {
        final SftpFilePane pane = new SftpFilePane();
        final JTextField path = new JTextField(30);
        final JLabel status = statusLabel();
        final JButton refresh = new JButton("Refresh");
        final JButton up = new JButton("Up");
        final JButton open = new JButton("Open directory");
        final JButton terminalDirectory = new JButton("Review Terminal Directory");
        private final JDialog owner;
        private String identity;
        private SftpEndpoint endpoint;
        private BooleanSupplier guard;
        private Supplier<Optional<SessionCurrentDirectory>> directory;
        private Future<?> loading;
        private boolean wasAvailable = true;

        Browser(JDialog owner, String identity, SftpEndpoint endpoint, BooleanSupplier guard,
                Supplier<Optional<SessionCurrentDirectory>> directory, String path) {
            this.owner = owner;
            this.identity = identity;
            this.endpoint = endpoint;
            this.guard = guard;
            this.directory = directory;
            this.path.setText(path);
            invalidateOnEdit(this.path, () -> {
                pane.invalidate();
                status.setText("Press Enter or Refresh to load this directory.");
                updateActions.run();
            });
            this.path.addActionListener(ignored -> load());
            refresh.addActionListener(ignored -> load());
            up.addActionListener(ignored -> navigate(endpoint instanceof SftpEndpoint.Local
                    ? parentPath(this.path.getText()) : parent(this.path.getText())));
            open.addActionListener(ignored -> {
                var selection = pane.selection();
                if (current().isPresent() && selection.size() == 1 && selection.getFirst().directory()) {
                    navigate(selection.getFirst().path());
                }
            });
            var table = pane.files();
            table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open-directory");
            table.getActionMap().put("open-directory", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent event) { open.doClick(0); }
            });
            table.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)
                            && table.rowAtPoint(event.getPoint()) >= 0) open.doClick(0);
                }
            });
            terminalDirectory.addActionListener(ignored -> {
                var observed = this.directory.get();
                if (observed.isPresent() && SessionInspector.confirmDirectory(owner, this.identity, observed.get())
                        && isAvailable() && this.directory.get().equals(observed)) navigate(observed.get().path());
            });
        }

        void switchTo(String label, SftpEndpoint next, BooleanSupplier live,
                      Supplier<Optional<SessionCurrentDirectory>> observed) {
            identity = label;
            endpoint = next;
            guard = live;
            directory = observed;
            wasAvailable = true;
            path.setText(next instanceof SftpEndpoint.Local ? localStart() : ".");
            if (isAvailable()) load();
            else refreshAvailability();
        }

        boolean isAvailable() { return !closed && endpoint != null && guard.getAsBoolean(); }

        Optional<SftpPaneState.Listing<SftpLocation, SftpFileEntry>> current() {
            return isAvailable() ? pane.current() : Optional.empty();
        }

        void refreshAvailability() {
            if (wasAvailable && !isAvailable() && !closed) {
                wasAvailable = false;
                if (loading != null) loading.cancel(true);
                pane.invalidate();
                status.setText(OperationDiagnostics.report(log, "SFTP endpoint", "SFTP_TARGET_UNAVAILABLE",
                        "The SFTP session is unavailable. Reopen this dialog or select a connected session."));
            }
        }

        void updateActions() {
            boolean available = isAvailable();
            path.setEnabled(available);
            refresh.setEnabled(available);
            up.setEnabled(available);
            var selection = pane.selection();
            open.setEnabled(current().isPresent() && selection.size() == 1 && selection.getFirst().directory());
            terminalDirectory.setVisible(endpoint instanceof SftpEndpoint.Remote);
            terminalDirectory.setEnabled(available && directory.get().isPresent());
        }

        void navigate(String destination) {
            path.setText(destination);
            load();
        }

        void load() {
            if (!isAvailable()) return;
            long generation = pane.invalidate();
            var requested = new SftpLocation(endpoint, path.getText());
            status.setText("Loading directory…");
            updateActions.run();
            if (loading != null) loading.cancel(true);
            loading = worker.submit(() -> {
                try {
                    var listing = transferService.listDirectory(requested);
                    SwingUtilities.invokeLater(() -> {
                        if (isAvailable() && pane.complete(generation, listing.directory(), listing.entries())) {
                            status.setText("Loaded " + listing.entries().size() + " entries");
                            updateActions.run();
                        }
                    });
                } catch (Exception failure) {
                    SwingUtilities.invokeLater(() -> {
                        if (isAvailable() && pane.isCurrent(generation)) {
                            status.setText(OperationDiagnostics.forFailure(log, "List SFTP directory", failure,
                                    "The directory could not be listed. Check the path and permissions, then retry."));
                        }
                    });
                }
            });
        }
    }

    private record RightChoice(String key, String label, SftpSessionTarget target) {
        @Override public String toString() { return label; }
    }

    private static final class SessionPicker {
        private final JComboBox<RightChoice> picker;
        private final Browser browser;
        private final Supplier<List<SftpSessionTarget>> available;
        private final SftpSessionTarget opening;
        private List<String> keys = List.of();
        private RightChoice selected = new RightChoice("", LOCAL, null);
        private boolean updating;

        SessionPicker(JComboBox<RightChoice> picker, Browser browser, Supplier<List<SftpSessionTarget>> available,
                      SftpSessionTarget opening) {
            this.picker = picker;
            this.browser = browser;
            this.available = available;
            this.opening = opening;
            picker.addActionListener(ignored -> select());
        }

        void refresh() {
            if (opening == null || picker.isPopupVisible()) return;
            var choices = new ArrayList<RightChoice>();
            choices.add(new RightChoice("", LOCAL, null));
            for (var target : available.get()) {
                if (!target.id().equals(opening.id()) && target.current().getAsBoolean()) {
                    choices.add(new RightChoice(target.id(), target.label(), target));
                }
            }
            var active = selected;
            if (active.target() != null && !active.target().current().getAsBoolean()) {
                active = new RightChoice(active.target().id() + "/unavailable",
                        active.target().label() + " (unavailable)", active.target());
                choices.add(active);
            }
            var next = choices.stream().map(choice -> choice.key() + " " + choice.label()).toList();
            if (keys.equals(next)) return;
            keys = next;
            updating = true;
            try {
                picker.setModel(new DefaultComboBoxModel<>(choices.toArray(RightChoice[]::new)));
                picker.setSelectedItem(active);
            } finally {
                updating = false;
            }
        }

        private void select() {
            if (updating || !(picker.getSelectedItem() instanceof RightChoice choice)) return;
            var target = choice.target();
            var previous = selected;
            if (choice.key().equals(previous.key())
                    && (previous.target() == null || previous.target().current().getAsBoolean())) return;
            selected = choice;
            if (target == null) {
                browser.switchTo(LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty);
                return;
            }
            if (!target.current().getAsBoolean()) return;
            // Invalidate the previous rows before the authentication prompt starts its event loop.
            browser.switchTo(target.label(), null, () -> false, Optional::empty);
            var endpoint = target.resolve().apply(browser.owner);
            if (selected != choice || !target.current().getAsBoolean()) return;
            var remote = endpoint.orElse(null);
            if (remote == null) {
                picker.setSelectedIndex(0);
                return;
            }
            browser.switchTo(target.label(), remote, target.current(), () -> target.directory().apply(remote));
        }
    }

    private static boolean confirmOverwrite(JDialog owner, boolean overwrite, String from, String to) {
        if (!overwrite) return true;
        Object[] choices = { "Overwrite", "Cancel" };
        return cz.auderis.audatty.app.gui.dialog.ResizableOptionPane.showOptionDialog(owner,
                "Copy " + from + "\nto " + to + " and replace an existing file?", "Review overwrite",
                javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) == 0;
    }

    private static JLabel statusLabel() {
        var label = new JLabel(" ");
        label.putClientProperty("html.disable", true);
        label.addPropertyChangeListener("text", event -> {
            String text = label.getText();
            label.setToolTipText(text.isBlank() ? null : "Status · " + text);
        });
        return label;
    }

    private static void invalidateOnEdit(JTextField field, Runnable invalidate) {
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent event) { invalidate.run(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent event) { invalidate.run(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent event) { invalidate.run(); }
        });
    }

    record TransferRequest(Path localDirectory, String fileName, String remoteFile, boolean overwrite,
                           long localGeneration, long remoteGeneration) {
        Path localFile() { return localDirectory.resolve(fileName); }
    }

    static String parent(String path) {
        String value = path == null || path.isBlank() ? "." : path;
        int slash = value.lastIndexOf('/', value.endsWith("/") ? value.length() - 2 : value.length() - 1);
        if (slash < 0) {
            return value.startsWith("/") ? "/" : ".";
        }
        if (slash == 0) {
            return "/";
        }
        return value.substring(0, slash);
    }

    private static String parentPath(String path) {
        final String pathValue = path == null || path.isBlank() ? "." : path;
        Path value = Path.of(pathValue)
                         .toAbsolutePath()
                         .normalize();
        Path parent = value.getParent();
        return parent == null ? value.toString() : parent.toString();
    }

    /**
     * Coordinates the child helper behavior for the surrounding workflow.
     */
    static String child(String directory, String name) {
        String value = directory == null || directory.isBlank() ? "." : directory;
        if (".".equals(value)) {
            return name;
        }
        return value.endsWith("/") ? value + name : value + '/' + name;
    }

    private void close() {
        closed = true;
        if (activeTransfer != null) {
            activeTransfer.cancel();
        }
        if (repaintProgress != null) {
            repaintProgress.stop();
        }
        worker.shutdownNow();
    }

    private void startTransfer(TransferControls controls, SftpTransferActivity activity, String message, Runnable refresh,
                               Function<SftpTransferListener, SftpTransferHandle> submit) {
        if (closed || activeTransfer != null) {
            return;
        }
        controls.setBusy(true);
        updateActions.run();
        controls.status().setText(message);
        controls.progress().setValue(0);
        controls.progress().setIndeterminate(true);
        activityConsumer.accept(activity);
        var initialProgress = new SftpTransferProgress(0, -1, false);
        var latestProgress = new AtomicReference<>(initialProgress);
        repaintProgress = new Timer(100, _ -> {
            var current = latestProgress.get();
            if (!closed && controls.cancel().isEnabled() && current != initialProgress) {
                controls.progress().setIndeterminate(current.totalBytes() < 0);
                controls.progress().setValue(progressPercent(current));
                controls.status().setText(current.totalBytes() < 0
                        ? "Transferred " + current.transferredBytes() + " bytes"
                        : "Transferred " + current.transferredBytes() + " of " + current.totalBytes() + " bytes");
            }
        });
        repaintProgress.start();
        SftpTransferListener listener = new SftpTransferListener() {
            @Override
            public void onProgress(SftpTransferProgress transferProgress) {
                latestProgress.set(transferProgress);
            }

            @Override
            public void onCompleted() {
                var current = latestProgress.get();
                finishTransfer(controls, activity.completed(current.transferredBytes(), current.totalBytes()),
                        "Transfer completed (" + current.transferredBytes() + " bytes)", refresh);
            }

            @Override
            public void onCancelled() {
                var current = latestProgress.get();
                finishTransfer(controls, activity.cancelled(current.transferredBytes(), current.totalBytes()),
                        "Transfer cancelled", null);
            }

            @Override
            public void onFailed(Exception exception) {
                var current = latestProgress.get();
                finishTransfer(controls, activity.failed(current.transferredBytes(), current.totalBytes()),
                        OperationDiagnostics.forFailure(log, "Transfer SFTP file", exception,
                                "The transfer failed. Check the connection and permissions, refresh the file lists, and verify the destination before retrying."), null);
            }
        };
        try {
            activeTransfer = submit.apply(listener);
        } catch (RejectedExecutionException rejected) {
            listener.onFailed(rejected);
        }
    }

    private static int progressPercent(SftpTransferProgress progress) {
        if (progress.totalBytes() <= 0) {
            return 0;
        }
        // Completed byte counts still need to be successfully published.
        return (int) Math.min(99, progress.transferredBytes() * 100.0 / progress.totalBytes());
    }

    private void finishTransfer(TransferControls controls, SftpTransferActivity activity, String message, Runnable refresh) {
        SwingUtilities.invokeLater(() -> {
            repaintProgress.stop();
            repaintProgress = null;
            activeTransfer = null;
            activityConsumer.accept(activity);
            if (!closed) {
                controls.progress().setIndeterminate(false);
                controls.setBusy(false);
                updateActions.run();
                controls.status().setText(message);
                if (refresh != null) {
                    controls.progress().setValue(100);
                    refresh.run();
                }
            }
        });
    }

    private record TransferControls(JLabel status, JProgressBar progress, JButton cancel, JButton download, JButton upload) {
        void setBusy(boolean busy) {
            cancel.setEnabled(busy);
            download.setEnabled(!busy);
            upload.setEnabled(!busy);
        }
    }


    /**
     * Provides entry renderer behavior for desktop application code.
     */
}
