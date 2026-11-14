package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpTransferHandle;
import cz.auderis.audatty.ssh.SftpTransferListener;
import cz.auderis.audatty.ssh.SftpTransferProgress;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.function.Consumer;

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
    private boolean closed;

    SftpTransferDialog(SftpTransferService transferService) {
        this(transferService, ignored -> {
        });
    }

    SftpTransferDialog(SftpTransferService transferService, Consumer<SftpTransferActivity> activityConsumer) {
        this.transferService = transferService;
        this.activityConsumer = activityConsumer == null ? ignored -> {
        } : activityConsumer;
    }

    void show(JFrame owner, SshConnectionParameters parameters) {
        show(owner, parameters, SftpInitialDirectory.none());
    }

    /**
     * Shows the show UI or diagnostic view.
     */
    void show(JFrame owner, SshConnectionParameters parameters, SftpInitialDirectory initialDirectory) {
        show(owner, parameters, initialDirectory, false);
    }

    void show(JFrame owner, SshConnectionParameters parameters, SftpInitialDirectory initialDirectory, boolean useInitialDirectory) {
        SftpInitialDirectory startDirectory = initialDirectory == null ? SftpInitialDirectory.none() : initialDirectory;
        log.info("Opening SFTP window host={} port={} username={} initialDirectoryAvailable={} initialDirectoryTrusted={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                startDirectory.available(),
                startDirectory.trusted());
        JDialog dialog = new JDialog(owner, "SFTP Transfer", false);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        boolean useSuggested = useInitialDirectory && startDirectory.available() && startDirectory.trusted();
        JTextField remoteDirectory = new JTextField(useSuggested ? startDirectory.path() : ".", 32);
        JList<SftpFileEntry> entries = new JList<>(entryModel);
        entries.setCellRenderer(new EntryRenderer());
        final String initialLocalDirectory = Path.of(".")
                                                 .toAbsolutePath()
                                                 .normalize()
                                                 .toString();
        JTextField localDirectory = new JTextField(initialLocalDirectory, 32);
        JList<File> localEntries = new JList<>(localEntryModel);
        localEntries.setCellRenderer(new LocalEntryRenderer());
        JLabel status = new JLabel(" ");
        JProgressBar progress = new JProgressBar(0, 100);
        JCheckBox followCurrentDirectory = new JCheckBox("Use terminal current directory");
        followCurrentDirectory.setEnabled(startDirectory.available() && startDirectory.trusted());
        followCurrentDirectory.setSelected(useSuggested);
        followCurrentDirectory.setToolTipText(startDirectory.detail());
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

        JPanel remotePanel = new JPanel(new MigLayout("insets 8, fill", "[][grow][]", "[][][grow][]"));
        remotePanel.add(new JLabel("Remote directory"), "");
        remotePanel.add(remoteDirectory, "growx");
        remotePanel.add(refresh, "wrap");
        remotePanel.add(new JLabel("Start directory"), "");
        remotePanel.add(followCurrentDirectory, "span 2, growx, wrap");
        remotePanel.add(new JScrollPane(entries), "span 3, grow, wrap");
        remotePanel.add(up, "split 3");
        remotePanel.add(open);
        remotePanel.add(download, "wrap");

        JPanel localPanel = new JPanel(new MigLayout("insets 8, fill", "[][grow][]", "[][grow][]"));
        localPanel.add(new JLabel("Local directory"), "");
        localPanel.add(localDirectory, "growx");
        localPanel.add(refreshLocal, "wrap");
        localPanel.add(new JScrollPane(localEntries), "span 3, grow, wrap");
        localPanel.add(localUp, "split 4");
        localPanel.add(openLocal);
        localPanel.add(upload);
        localPanel.add(overwrite, "wrap");

        JSplitPane fileSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, remotePanel, localPanel);
        fileSplit.setResizeWeight(0.5);

        JPanel panel = new JPanel(new MigLayout("insets 12, fill", "[grow]", "[][grow][][]"));
        panel.add(new ConnectionInfoPanel(parameters), "growx, wrap");
        panel.add(fileSplit, "grow, wrap");
        panel.add(cancel, "right, wrap");
        panel.add(progress, "growx, wrap");
        panel.add(status, "growx");
        dialog.setContentPane(panel);
        dialog.setSize(980, 620);
        dialog.setLocationRelativeTo(owner);

        Runnable load = () -> {
            final String remoteDirectoryName = remoteDirectory.getText();
            loadDirectory(dialog, parameters, remoteDirectoryName, status);
        };
        Runnable loadLocal = () -> {
            final String localDirectoryName = localDirectory.getText();
            loadLocalDirectory(localDirectoryName, status);
        };
        followCurrentDirectory.addActionListener(event -> {
            if (followCurrentDirectory.isSelected()) {
                log.info("SFTP follow terminal current directory selected path={} trusted={}", startDirectory.path(), startDirectory.trusted());
                remoteDirectory.setText(startDirectory.path());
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
            if (selected != null && selected.directory()) {
                final String remoteDirectoryName = remoteDirectory.getText();
                final String childDirectory = child(remoteDirectoryName, selected.name());
                remoteDirectory.setText(childDirectory);
                load.run();
            }
        });
        openLocal.addActionListener(event -> {
            File selected = localEntries.getSelectedValue();
            if (selected != null && selected.isDirectory()) {
                final String selectedDirectory = selected.toPath()
                                                         .toAbsolutePath()
                                                         .normalize()
                                                         .toString();
                localDirectory.setText(selectedDirectory);
                loadLocal.run();
            }
        });
        download.addActionListener(event -> {
            SftpFileEntry selected = entries.getSelectedValue();
            if (selected == null || selected.directory()) {
                return;
            }
            try {
                Path selectedDirectory = Path.of(localDirectory.getText());
                boolean replace = overwrite.isSelected();
                startTransfer(controls, SftpTransferActivity.started("DOWNLOAD", replace),
                        "Downloading " + selected.name() + "...", loadLocal,
                        listener -> transferService.download(parameters, selected.path(), selectedDirectory, selected.name(), replace, listener));
            } catch (InvalidPathException invalid) {
                status.setText("Invalid local directory");
            }
        });
        upload.addActionListener(event -> {
            File selected = localEntries.getSelectedValue();
            if (selected != null && selected.isFile()) {
                Path localPath = selected.toPath();
                final String fileName = localPath.getFileName()
                                                 .toString();
                final String remoteDirectoryName = remoteDirectory.getText();
                String remotePath = child(remoteDirectoryName, fileName);
                boolean replace = overwrite.isSelected();
                startTransfer(controls, SftpTransferActivity.started("UPLOAD", replace),
                        "Uploading " + fileName + "...", load,
                        listener -> transferService.upload(parameters, localPath, remotePath, replace, listener));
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

    /**
     * Loads the load directory state into the current view.
     */
    private void loadDirectory(JDialog dialog, SshConnectionParameters parameters, String directory, JLabel status) {
        log.info("SFTP remote directory load requested host={} port={} username={} directory={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                directory);
        status.setText("Loading " + directory + "...");
        worker.submit(() -> {
            try {
                List<SftpFileEntry> entries = transferService.list(parameters, directory);
                log.debug("SFTP remote directory loaded host={} port={} username={} directory={} entryCount={}",
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        directory,
                        entries.size());
                SwingUtilities.invokeLater(() -> {
                    if (closed) {
                        return;
                    }
                    entryModel.clear();
                    entries.forEach(entryModel::addElement);
                    status.setText("Loaded " + entries.size() + " entr" + (entries.size() == 1 ? "y" : "ies"));
                });
            } catch (Exception exception) {
                log.warn("SFTP directory load failed host={} port={} username={} directory={}",
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        directory,
                        exception);
                SwingUtilities.invokeLater(() -> {
                    if (closed) {
                        return;
                    }
                    final String errorMessage = exception.getMessage();
                    status.setText("Load failed: " + errorMessage);
                    JOptionPane.showMessageDialog(dialog, errorMessage, "SFTP Error", JOptionPane.ERROR_MESSAGE);
                });
            }
        });
    }

    private void loadLocalDirectory(String directory, JLabel status) {
        final String directoryName = directory == null || directory.isBlank() ? "." : directory;
        File dir;
        try {
            dir = Path.of(directoryName).toFile();
        } catch (InvalidPathException invalid) {
            localEntryModel.clear();
            status.setText("Invalid local directory");
            return;
        }
        log.info("SFTP local directory load requested directory={}", dir);
        File[] files = dir.listFiles();
        localEntryModel.clear();
        if (files == null) {
            log.warn("SFTP local directory cannot be read directory={}", dir);
            status.setText("Local directory cannot be read: " + dir);
            return;
        }
        Arrays.stream(files)
              .sorted((left, right) -> {
                  if (left.isDirectory() != right.isDirectory()) {
                      return left.isDirectory() ? -1 : 1;
                  }
                  return left.getName()
                             .compareToIgnoreCase(right.getName());
              })
              .forEach(localEntryModel::addElement);
        log.debug("SFTP local directory loaded directory={} entryCount={}", dir, localEntryModel.size());
    }

    private static String parent(String path) {
        String value = path == null || path.isBlank() ? "." : path;
        int slash = value.lastIndexOf('/');
        if (slash <= 0) {
            return ".";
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
        worker.shutdownNow();
    }

    private void startTransfer(TransferControls controls, SftpTransferActivity activity, String message, Runnable refresh,
                               Function<SftpTransferListener, SftpTransferHandle> submit) {
        if (closed || activeTransfer != null) {
            return;
        }
        controls.setBusy(true);
        controls.status().setText(message);
        controls.progress().setValue(0);
        activityConsumer.accept(activity);
        SftpTransferListener listener = new SftpTransferListener() {
            private long transferredBytes;
            private long totalBytes = -1;

            @Override
            public void onProgress(SftpTransferProgress transferProgress) {
                transferredBytes = transferProgress.transferredBytes();
                totalBytes = transferProgress.totalBytes();
                SwingUtilities.invokeLater(() -> {
                    if (!closed && controls.cancel().isEnabled()) {
                        if (transferProgress.totalBytes() > 0) {
                            int percent = (int) Math.min(100, transferProgress.transferredBytes() * 100.0 / transferProgress.totalBytes());
                            controls.progress().setValue(percent);
                        }
                        controls.status().setText("Transferred " + transferProgress.transferredBytes() + " byte(s)");
                    }
                });
            }

            @Override
            public void onCompleted() {
                finishTransfer(controls, activity.completed(transferredBytes, totalBytes), "Transfer completed", refresh);
            }

            @Override
            public void onCancelled() {
                finishTransfer(controls, activity.cancelled(transferredBytes, totalBytes), "Transfer cancelled", null);
            }

            @Override
            public void onFailed(Exception exception) {
                finishTransfer(controls, activity.failed(transferredBytes, totalBytes), "Transfer failed: " + exception.getMessage(), null);
            }
        };
        try {
            activeTransfer = submit.apply(listener);
        } catch (RejectedExecutionException rejected) {
            listener.onFailed(rejected);
        }
    }

    private void finishTransfer(TransferControls controls, SftpTransferActivity activity, String message, Runnable refresh) {
        SwingUtilities.invokeLater(() -> {
            activeTransfer = null;
            activityConsumer.accept(activity);
            if (!closed) {
                controls.setBusy(false);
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
