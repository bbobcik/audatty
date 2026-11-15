package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpTransferHandle;
import cz.auderis.audatty.ssh.SftpTransferListener;
import cz.auderis.audatty.ssh.SftpTransferProgress;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Dimension;
import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Provides sftp transfer dialog behavior for desktop application code.
 */

@Slf4j
final class SftpTransferDialog {

    private final SftpTransferService transferService;
    private final Consumer<SftpTransferActivity> activityConsumer;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual()
                                                                                   .name("audatty-sftp-ui-", 0)
                                                                                   .factory());
    private final DefaultListModel<SftpFileEntry> entryModel = new DefaultListModel<>();
    private final DefaultListModel<File> localEntryModel = new DefaultListModel<>();
    private SftpTransferHandle activeTransfer;
    private Timer repaintProgress;
    private Future<?> remoteLoad;
    private final SftpPaneState<String, SftpFileEntry> remotePane = new SftpPaneState<>();
    private final SftpPaneState<Path, File> localPane = new SftpPaneState<>();
    private Runnable updateActions = () -> { };
    private boolean closed;

    SftpTransferDialog(SftpTransferService transferService, Consumer<SftpTransferActivity> activityConsumer) {
        this.transferService = transferService;
        this.activityConsumer = activityConsumer == null ? ignored -> {
        } : activityConsumer;
    }

    void show(JFrame owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initialDirectory,
              Supplier<Optional<SessionCurrentDirectory>> suggestedDirectory) {
        log.info("Opening SFTP window host={} port={} username={}",
                parameters.host(),
                parameters.port(),
                parameters.username());
        JDialog dialog = new JDialog(owner, "SFTP Transfer", false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        JTextField remoteDirectory = new JTextField(initialDirectory.map(SessionCurrentDirectory::path).orElse("."), 32);
        JList<SftpFileEntry> entries = new JList<>(entryModel);
        entries.setCellRenderer(new EntryRenderer());
        entries.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        final String initialLocalDirectory = Path.of(".")
                                                 .toAbsolutePath()
                                                 .normalize()
                                                 .toString();
        JTextField localDirectory = new JTextField(initialLocalDirectory, 32);
        JList<File> localEntries = new JList<>(localEntryModel);
        localEntries.setCellRenderer(new LocalEntryRenderer());
        JLabel status = statusLabel();
        JLabel remoteStatus = statusLabel();
        JLabel localStatus = statusLabel();
        JProgressBar progress = new JProgressBar(0, 100);
        JButton followCurrentDirectory = new JButton("Review Terminal Directory");
        followCurrentDirectory.setEnabled(suggestedDirectory.get().isPresent());
        JCheckBox overwrite = new JCheckBox("Overwrite");
        JButton refresh = new JButton("Refresh");
        JButton refreshLocal = new JButton("Refresh");
        JButton up = new JButton("Up");
        JButton localUp = new JButton("Up");
        JButton open = new JButton("Open");
        JButton openLocal = new JButton("Open");
        JButton download = new JButton("Download");
        JButton upload = new JButton("Upload");
        JButton cancel = new JButton("Cancel");
        cancel.setEnabled(false);
        TransferControls controls = new TransferControls(status, progress, cancel, download, upload);

        var downloadDrop = new JLabel("Drop here to download (no overwrite)", JLabel.CENTER);
        downloadDrop.setBorder(BorderFactory.createEtchedBorder());
        downloadDrop.setMinimumSize(new Dimension(downloadDrop.getMinimumSize().width,
                followCurrentDirectory.getPreferredSize().height));
        var remotePanel = filePane("Remote directory", remoteDirectory, refresh, entries, followCurrentDirectory,
                remoteStatus, up, open, download);
        var localPanel = filePane("Local directory", localDirectory, refreshLocal, localEntries, downloadDrop,
                localStatus, localUp, openLocal, upload, overwrite);

        JSplitPane fileSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, remotePanel, localPanel);
        fileSplit.setResizeWeight(0.5);

        JPanel panel = new JPanel(new MigLayout("insets 12, fill", "[grow,fill]", "[][grow,fill][]"));
        panel.add(new ConnectionInfoPanel(parameters), "growx, wrap");
        panel.add(fileSplit, "wrap");
        var footer = new JPanel(new MigLayout("insets 0, fillx", "[grow,fill][][]", "[]"));
        footer.add(status, "wmin 0");
        footer.add(progress);
        footer.add(cancel);
        panel.add(footer, "growx");
        dialog.setContentPane(panel);
        panel.setPreferredSize(new Dimension(980, 620));
        dialog.pack();
        dialog.setMinimumSize(dialog.getMinimumSize());
        dialog.setLocationRelativeTo(owner);

        Runnable load = () -> {
            final String remoteDirectoryName = remoteDirectory.getText();
            loadDirectory(parameters, remoteDirectoryName, remoteStatus);
        };
        Runnable loadLocal = () -> {
            final String localDirectoryName = localDirectory.getText();
            loadLocalDirectory(localDirectoryName, localStatus);
        };
        updateActions = () -> {
            var remote = entries.getSelectedValue();
            var local = localEntries.getSelectedValue();
            boolean remoteReady = remotePane.current().isPresent();
            boolean localReady = localPane.current().isPresent();
            boolean idle = !closed && activeTransfer == null && !cancel.isEnabled();
            open.setEnabled(idle && remoteReady && remote != null && remote.directory());
            openLocal.setEnabled(idle && localReady && local != null && local.isDirectory());
            download.setEnabled(idle && localReady && remoteReady && remote != null && !remote.directory());
            upload.setEnabled(idle && localReady && remoteReady && local != null && local.isFile());
            if (idle) {
                String target = upload.isEnabled() ? local.getName() + " → " + remotePane.current().orElseThrow().path()
                        : download.isEnabled() ? remote.name() + " → " + localPane.current().orElseThrow().path() : " ";
                status.setText(target);
            }
        };
        invalidateOnEdit(remoteDirectory, () -> {
            remotePane.invalidate();
            entryModel.clear();
            remoteStatus.setText("Press Enter or Refresh to load this directory.");
            updateActions.run();
        });
        invalidateOnEdit(localDirectory, () -> {
            localPane.invalidate();
            localEntryModel.clear();
            localStatus.setText("Press Enter or Refresh to load this directory.");
            updateActions.run();
        });
        entries.addListSelectionListener(event -> updateActions.run());
        localEntries.addListSelectionListener(event -> updateActions.run());
        installOpenGesture(entries, open);
        installOpenGesture(localEntries, openLocal);
        dialog.getRootPane().registerKeyboardAction(event -> {
            if (activeTransfer == null) dialog.dispose();
        }, javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        updateActions.run();
        followCurrentDirectory.addActionListener(event -> {
            var candidate = suggestedDirectory.get();
            if (candidate.isEmpty()) {
                remoteStatus.setText("No recent terminal directory for this connection");
                return;
            }
            var directory = candidate.get();
            if (SessionInspector.confirmDirectory(dialog, parameters.username() + "@" + parameters.host(), directory)) {
                if (closed || suggestedDirectory.get().filter(directory::equals).isEmpty()) {
                    remoteStatus.setText("Terminal directory changed or is no longer available");
                    return;
                }
                remoteDirectory.setText(directory.path());
                load.run();
            }
        });
        refresh.addActionListener(event -> load.run());
        refreshLocal.addActionListener(event -> loadLocal.run());
        remoteDirectory.addActionListener(event -> load.run());
        localDirectory.addActionListener(event -> loadLocal.run());
        up.addActionListener(event -> {
            final String remoteDirectoryName = remoteDirectory.getText();
            final String parentDirectory = parent(remoteDirectoryName);
            remoteDirectory.setText(parentDirectory);
            load.run();
        });
        localUp.addActionListener(event -> {
            final String localDirectoryName = localDirectory.getText();
            final String parentDirectory = parentPath(localDirectoryName);
            localDirectory.setText(parentDirectory);
            loadLocal.run();
        });
        open.addActionListener(event -> {
            SftpFileEntry selected = entries.getSelectedValue();
            if (open.isEnabled() && selected != null && selected.directory()) {
                remoteDirectory.setText(selected.path());
                load.run();
            }
        });
        openLocal.addActionListener(event -> {
            File selected = localEntries.getSelectedValue();
            if (openLocal.isEnabled() && selected != null && selected.isDirectory()) {
                final String selectedDirectory = selected.toPath()
                                                         .toAbsolutePath()
                                                         .normalize()
                                                         .toString();
                localDirectory.setText(selectedDirectory);
                loadLocal.run();
            }
        });
        Function<Boolean, Optional<TransferRequest>> downloadRequest = replace -> {
            if (!download.isEnabled()) return Optional.empty();
            var row = entries.getSelectedValue();
            return Optional.of(transferRequest(row.name(), ignored -> row.path(), replace));
        };
        download.addActionListener(event -> downloadRequest.apply(overwrite.isSelected()).ifPresent(request -> {
            if (confirmOverwrite(dialog, request.overwrite(), request.remoteFile(), request.localFile().toString())
                    && downloadRequest.apply(request.overwrite()).filter(request::equals).isPresent()) {
                download(parameters, controls, request, loadLocal);
            }
        }));
        new SftpDownloadDrag<>(entries, downloadDrop, () -> downloadRequest.apply(false),
                request -> download(parameters, controls, request, loadLocal));
        entries.setDragEnabled(true);
        upload.addActionListener(event -> {
            if (!upload.isEnabled()) return;
            File selected = localEntries.getSelectedValue();
            if (selected != null && selected.isFile()) {
                var request = transferRequest(selected.getName(), directory -> child(directory, selected.getName()),
                        overwrite.isSelected());
                if (!confirmOverwrite(dialog, request.overwrite(), request.localFile().toString(), request.remoteFile())
                        || !upload.isEnabled() || selected != localEntries.getSelectedValue()
                        || !localPane.isCurrent(request.localGeneration()) || !remotePane.isCurrent(request.remoteGeneration())) return;
                startTransfer(controls, SftpTransferActivity.started("UPLOAD", request.overwrite()),
                        "Uploading " + request.fileName() + "...", load,
                        listener -> transferService.upload(parameters, request.localFile(), request.remoteFile(), request.overwrite(), listener));
            }
        });
        cancel.addActionListener(event -> {
            if (activeTransfer != null) {
                log.info("SFTP transfer cancellation requested");
                activeTransfer.cancel();
                cancel.setEnabled(false);
                status.setText("Cancelling transfer...");
            }
        });
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowOpened(java.awt.event.WindowEvent event) {
                log.info("SFTP window opened host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                if (initialDirectory.isPresent() && suggestedDirectory.get().filter(initialDirectory.get()::equals).isEmpty()) {
                    remoteDirectory.setText(".");
                }
                load.run();
                loadLocal.run();
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowClosing(java.awt.event.WindowEvent event) {
                close();
            }

            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                log.info("SFTP window closed host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                close();
            }
        });
        dialog.setVisible(true);
    }

    private TransferRequest transferRequest(String fileName, Function<String, String> resolveRemoteFile, boolean overwrite) {
        var remote = remotePane.current().orElseThrow();
        var local = localPane.current().orElseThrow();
        return new TransferRequest(local.path(), fileName, resolveRemoteFile.apply(remote.path()), overwrite,
                local.generation(), remote.generation());
    }

    private static boolean confirmOverwrite(JDialog owner, boolean overwrite, String from, String to) {
        if (!overwrite) return true;
        Object[] choices = { "Overwrite", "Cancel" };
        return cz.auderis.audatty.app.gui.dialog.ResizableOptionPane.showOptionDialog(owner,
                "Copy " + from + "\nto " + to + " and replace an existing file?", "Review overwrite",
                javax.swing.JOptionPane.DEFAULT_OPTION, javax.swing.JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) == 0;
    }

    private static JPanel filePane(
            String title, JTextField path, JButton refresh, JList<?> files, JComponent shortcut, JLabel status,
            JComponent... actions
    ) {
        var pane = new JPanel(new MigLayout("insets 8, fill", "[grow,fill][]", "[][][grow,fill][][][]"));
        JLabel label = new JLabel(title);
        label.setLabelFor(path);
        pane.add(label, "span, wrap");
        pane.add(path, "wmin 0");
        pane.add(refresh, "wrap");
        pane.add(new JScrollPane(files), "span, wmin 0, hmin 80, wrap");
        var actionRow = new JPanel(new MigLayout("insets 0", "", "[]"));
        for (JComponent action : actions) {
            actionRow.add(action);
        }
        pane.add(actionRow, "span, wrap");
        pane.add(shortcut, "span, wrap");
        pane.add(status, "span, wmin 0, wrap");
        return pane;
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

    private static void installOpenGesture(JList<?> list, JButton open) {
        list.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ENTER, 0), "open-directory");
        list.getActionMap().put("open-directory", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) { open.doClick(0); }
        });
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent event) { showPopup(event); }
            @Override public void mouseReleased(java.awt.event.MouseEvent event) { showPopup(event); }

            @Override public void mouseClicked(java.awt.event.MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (event.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(event)
                        && index >= 0 && list.getCellBounds(index, index).contains(event.getPoint())) open.doClick(0);
            }

            private void showPopup(java.awt.event.MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (!event.isPopupTrigger() || index < 0
                        || !list.getCellBounds(index, index).contains(event.getPoint())) return;
                list.setSelectedIndex(index);
                if (!open.isEnabled()) return;
                var menu = new javax.swing.JPopupMenu();
                var item = new javax.swing.JMenuItem("Open directory");
                item.addActionListener(action -> {
                    if (index == list.getSelectedIndex()) open.doClick(0);
                });
                menu.add(item);
                menu.show(list, event.getX(), event.getY());
            }
        });
    }

    private void download(SshConnectionParameters parameters, TransferControls controls, TransferRequest request, Runnable refresh) {
        startTransfer(controls, SftpTransferActivity.started("DOWNLOAD", request.overwrite()),
                "Downloading " + request.fileName() + "...", refresh,
                listener -> transferService.download(parameters, request.remoteFile(), request.localDirectory(), request.fileName(),
                        request.overwrite(), listener));
    }

    record TransferRequest(Path localDirectory, String fileName, String remoteFile, boolean overwrite,
                           long localGeneration, long remoteGeneration) {
        Path localFile() { return localDirectory.resolve(fileName); }
    }

    private void loadDirectory(SshConnectionParameters parameters, String directory, JLabel status) {
        log.info("SFTP remote directory load requested host={} port={} username={} directory={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                directory);
        status.setText("Loading " + directory + "...");
        long loadVersion = remotePane.invalidate();
        entryModel.clear();
        updateActions.run();
        if (remoteLoad != null) {
            remoteLoad.cancel(true);
        }
        remoteLoad = worker.submit(() -> {
            try {
                List<SftpFileEntry> entries = transferService.list(parameters, directory);
                log.debug("SFTP remote directory loaded host={} port={} username={} directory={} entryCount={}",
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        directory,
                        entries.size());
                SwingUtilities.invokeLater(() -> {
                    if (closed || !remotePane.complete(loadVersion, directory, entries)) {
                        return;
                    }
                    entries.forEach(entryModel::addElement);
                    status.setText("Loaded " + entries.size() + " entr" + (entries.size() == 1 ? "y" : "ies"));
                    updateActions.run();
                });
            } catch (Exception exception) {
                SwingUtilities.invokeLater(() -> {
                    if (closed || !remotePane.isCurrent(loadVersion)) {
                        return;
                    }
                    status.setText(OperationDiagnostics.forFailure(log, "List remote SFTP directory", exception,
                            "The remote directory could not be listed. Check the path and account permissions, or browse from the home directory."));
                });
            }
        });
    }

    private void loadLocalDirectory(String directory, JLabel status) {
        long version = localPane.invalidate();
        localEntryModel.clear();
        updateActions.run();
        final String directoryName = directory == null || directory.isBlank() ? "." : directory;
        File dir;
        try {
            dir = Path.of(directoryName).toFile();
        } catch (InvalidPathException invalid) {
            localEntryModel.clear();
            status.setText(OperationDiagnostics.report(log, "List local SFTP directory", "INVALID_PATH",
                    "The local path is invalid. Browse to a valid directory and retry."));
            return;
        }
        log.info("SFTP local directory load requested directory={}", dir);
        status.setText("Loading local directory…");
        worker.submit(() -> {
            File[] files = dir.listFiles();
            var entries = files == null ? null : Arrays.stream(files)
                    .sorted(java.util.Comparator.comparing(File::isDirectory).reversed()
                            .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
            SwingUtilities.invokeLater(() -> {
                if (closed || !localPane.isCurrent(version)) return;
                if (entries == null) {
                    status.setText(OperationDiagnostics.report(log, "List local SFTP directory", "UNREADABLE_DIRECTORY",
                            "The local directory could not be read. Check directory permissions or choose another directory."));
                    return;
                }
                localPane.complete(version, dir.toPath().toAbsolutePath().normalize(), entries);
                entries.forEach(localEntryModel::addElement);
                status.setText("Loaded " + entries.size() + " entries");
                updateActions.run();
            });
        });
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
    private static final class EntryRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        /**
         * {@inheritDoc}
         */
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            if (value instanceof SftpFileEntry entry) {
                label.setText((entry.directory() ? "[dir] " : "      ") + entry.name() + "  " + entry.size() + " bytes");
            }
            return label;
        }
    }

    /**
     * Provides local entry renderer behavior for the surrounding package.
     */
    private static final class LocalEntryRenderer extends DefaultListCellRenderer {

        private static final long serialVersionUID = 1L;

        /**
         * {@inheritDoc}
         */
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            if (value instanceof File file) {
                label.setText((file.isDirectory() ? "[dir] " : "      ") + file.getName());
            }
            return label;
        }
    }

}
