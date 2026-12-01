package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpLocation;
import cz.auderis.audatty.ssh.SftpTransferService;

import javax.swing.*;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.*;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns one pane's navigation, endpoint availability and asynchronous listing. */
final class SftpBrowser {
    final SftpFilePane pane = new SftpFilePane();
    final JTextField path = new JTextField(30);
    final JLabel status = statusLabel();
    final JButton refresh = new JButton("Refresh");
    final JButton up = new JButton("Up");
    final JButton open = new JButton("Open directory");
    final JButton terminalDirectory = new JButton("Review Terminal Directory");
    final JButton protocol = new JButton("Protocol…");
    private Optional<SftpTransferService.ProtocolDetails> protocolDetails = Optional.empty();
    private final Supplier<Window> owner;
    private String identity;
    private SftpEndpoint endpoint;
    private BooleanSupplier guard;
    private Supplier<Optional<SessionCurrentDirectory>> directory;
    private Future<?> loading;
    private Consumer<SftpTransferActivity> activity = ignored -> {};
    private Supplier<Consumer<SftpTransferActivity>> journal = () -> ignored -> {};
    private boolean wasAvailable = true;
    private final SftpTransferService transferService;
    private final ExecutorService worker;
    private final BooleanSupplier closed;
    private final Runnable updateActions;
    private final org.slf4j.Logger log;

    SftpBrowser(Supplier<Window> owner, String identity, SftpEndpoint endpoint, BooleanSupplier guard,
            Supplier<Optional<SessionCurrentDirectory>> directory, String path, SftpTransferService transferService,
            ExecutorService worker, BooleanSupplier closed, Runnable updateActions, org.slf4j.Logger log) {
        this.transferService = transferService;
        this.worker = worker;
        this.closed = closed;
        this.updateActions = updateActions;
        this.log = log;
        this.owner = owner;
        this.identity = identity;
        this.endpoint = endpoint;
        this.guard = guard;
        this.directory = directory;
        this.path.setText(path);
        protocol.addActionListener(ignored -> showProtocolDetails());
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
            if (observed.isPresent() && confirmDirectory(owner(), this.identity, observed.get())
                    && isAvailable() && this.directory.get().equals(observed)) navigate(observed.get().path());
        });
    }

    void switchTo(String label, SftpEndpoint next, BooleanSupplier live,
                  Supplier<Optional<SessionCurrentDirectory>> observed, Consumer<SftpTransferActivity> activity,
                  Supplier<Consumer<SftpTransferActivity>> journal) {
        identity = label;
        endpoint = next;
        protocolDetails = Optional.empty();
        guard = live;
        directory = observed;
        this.activity = activity;
        this.journal = journal;
        wasAvailable = true;
        path.setText(next instanceof SftpEndpoint.Local ? localStart() : ".");
        if (isAvailable()) load();
        else refreshAvailability();
    }

    boolean isAvailable() { return !closed.getAsBoolean() && endpoint != null && guard.getAsBoolean(); }

    Window owner() { return owner.get(); }
    String identity() { return identity; }
    SftpEndpoint endpoint() { return endpoint; }
    BooleanSupplier guard() { return guard; }
    Consumer<SftpTransferActivity> activity() { return activity; }
    Supplier<Consumer<SftpTransferActivity>> journal() { return journal; }
    void setActivity(Consumer<SftpTransferActivity> activity) { this.activity = activity; }
    void setJournal(Supplier<Consumer<SftpTransferActivity>> journal) { this.journal = journal; }

    Optional<SftpPaneState.Listing<SftpLocation, SftpFileEntry>> current() {
        return isAvailable() ? pane.current() : Optional.empty();
    }

    void refreshAvailability() {
        if (wasAvailable && !isAvailable() && !closed.getAsBoolean()) {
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
        protocol.setVisible(endpoint instanceof SftpEndpoint.Remote);
        protocol.setEnabled(available && protocolDetails.isPresent());
    }

    void navigate(String destination) {
        path.setText(destination);
        load();
    }

    void load() {
        if (!isAvailable()) return;
        long generation = pane.invalidate();
        protocolDetails = Optional.empty();
        var requested = new SftpLocation(endpoint, path.getText());
        status.setText("Loading directory…");
        updateActions.run();
        if (loading != null) loading.cancel(true);
        loading = worker.submit(() -> {
            try {
                var listing = transferService.listDirectory(requested);
                SwingUtilities.invokeLater(() -> {
                    if (isAvailable() && pane.complete(generation, listing.directory(), listing.entries())) {
                        protocolDetails = listing.protocolDetails();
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

    private void showProtocolDetails() {
        if (!isAvailable()) return;
        protocolDetails.ifPresent(details -> {
            var extensions = details.advertisedExtensions();
            var text = new JTextArea("SFTP version " + details.version() + "\n\n"
                    + (extensions.isEmpty() ? "No extensions advertised."
                    : "Advertised extensions\n" + String.join("\n", extensions)), 12, 48);
            text.setEditable(false);
            ResizableOptionPane.showMessageDialog(owner(), new JScrollPane(text),
                    "SFTP Protocol", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    static boolean confirmDirectory(Component owner, String session, SessionCurrentDirectory directory) {
        var description = new JTextArea("Open SFTP for " + safe(session) + " at the shell-reported directory\n"
                + safe(directory.path()), 4, 52);
        description.setEditable(false);
        Object[] choices = { "Open SFTP", "Cancel" };
        return ResizableOptionPane.showOptionDialog(owner, new JScrollPane(description), "Review SFTP Directory",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0;
    }

    private static String safe(String text) {
        return text.replace("\r", "\\r").replace("\n", "\\n");
    }

    static String localStart() { return Path.of(".").toAbsolutePath().normalize().toString(); }

    static JLabel statusLabel() {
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
}
