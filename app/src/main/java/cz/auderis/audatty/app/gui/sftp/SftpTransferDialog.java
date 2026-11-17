package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.ssh.*;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.Component;
import java.awt.Window;
import java.awt.event.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

@Slf4j
public final class SftpTransferDialog {
    public static boolean confirmDirectory(Component owner, String session, SessionCurrentDirectory directory) {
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

    private static final String LOCAL = "Local";
    private final SftpTransferService transferService;
    private final SftpPaneAppearance defaultAppearance;
    private final Consumer<SftpTransferActivity> activityConsumer;
    private final ExecutorService worker = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
            .name("audatty-sftp-ui-", 0).factory());
    private SftpCopyQueue queue;
    private JDialog window;
    private Runnable onClosed = () -> {};
    private Runnable updateActions = () -> {};
    private Consumer<JDialog> place = ignored -> {};
    private boolean closed;

    public SftpTransferDialog(SftpTransferService transferService, Consumer<SftpTransferActivity> activityConsumer, SftpPaneAppearance defaultAppearance) {
        this.defaultAppearance = defaultAppearance;
        this.transferService = transferService;
        this.activityConsumer = activityConsumer == null ? ignored -> {} : activityConsumer;
    }

    public void placeWith(Consumer<JDialog> placement) {
        place = placement;
    }

    public void showProfile(JFrame owner, SshConnectionParameters parameters, String profile, SftpPaneAppearance appearance) {
        show(owner, parameters, Optional.empty(), Optional::empty, null, List::of,
                profile + " · " + endpointLabel(parameters), appearance);
    }

    public void show(Window owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
              Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
              Supplier<List<SftpSessionTarget>> availableSessions) {
        String identity = source == null ? endpointLabel(parameters) : source.label();
        var appearance = source == null ? defaultAppearance
                : source.appearance();
        show(owner, parameters, initial, directory, source, availableSessions, identity, appearance);
    }

    private void show(Window owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
                      Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
                      Supplier<List<SftpSessionTarget>> availableSessions, String identity, SftpPaneAppearance appearance) {
        var dialog = new JDialog(owner, "SFTP Transfer");
        window = dialog;
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);

        var left = new Browser(dialog, identity, new SftpEndpoint.Remote(parameters, source == null ? null : source.expectedFingerprint()),
                source == null ? () -> true : source.current(), directory, initial.map(SessionCurrentDirectory::path).orElse("."));
        var right = new Browser(dialog, LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty, localStart());
        var rightPicker = new JComboBox<RightChoice>();
        rightPicker.setPrototypeDisplayValue(new RightChoice("sample", "Example profile #10 · user@host", null));

        var drop = new JLabel("Drop here to review a download", JLabel.CENTER);
        drop.setBorder(BorderFactory.createEtchedBorder());
        var download = new JButton("Copy →");
        var upload = new JButton("← Copy");
        var status = statusLabel();
        left.activity = activityConsumer;
        if (source != null) left.journal = source.journal();
        var queueViewRef = new AtomicReference<SftpQueueView>();
        queue = new SftpCopyQueue(transferService, worker, () -> {
            var view = queueViewRef.get();
            if (!closed && view != null) view.refresh();
        });
        var review = new SftpCopyReview(transferService, worker);
        var queueView = new SftpQueueView(dialog, queue, entry ->
                queue.prepareRetry(entry.id).whenComplete((plan, failure) -> SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    if (failure != null) {
                        status.setText(OperationDiagnostics.forFailure(log, "Prepare SFTP retry", failure,
                                "The copy could not be prepared again. Check the endpoints and try a new copy."));
                    } else {
                        review.show(dialog, plan, entry.target.source(), entry.target.destination()).ifPresent(approval -> {
                            if (!closed && entry.target.current().getAsBoolean()) queue.enqueue(plan, approval, entry.target);
                        });
                    }
                })));
        queueViewRef.set(queueView);

        var leftPanel = left.pane.panel(identityLabel(identity, appearance), "Left", left.path, left.refresh, left.up, left.open,
                left.terminalDirectory, left.status, download);
        var rightPanel = right.pane.panel(source == null ? identityLabel(LOCAL, defaultAppearance.local()) : rightPicker, "Right",
                right.path, right.refresh, right.up, right.open, right.terminalDirectory, right.status, upload, drop);

        left.pane.setAppearance(appearance);
        right.pane.setAppearance(defaultAppearance.local());
        rightPicker.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focused) {
                var label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
                label.putClientProperty("html.disable", true);
                if (value instanceof RightChoice choice) label.setIcon((choice.target() == null
                        ? defaultAppearance.local() : choice.target().appearance()).icon());
                return label;
            }
        });
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightPanel);
        split.setResizeWeight(0.5);
        var content = new JPanel(new MigLayout("insets 12, fill, hidemode 3", "[grow,fill]", "[grow,fill][][]"));
        content.add(split, "wrap");
        content.add(queueView.panel, "growx, wrap");
        content.add(status, "growx, wmin 0");
        dialog.setContentPane(content);
        content.setPreferredSize(new Dimension(1050, 650));
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        place.accept(dialog);

        updateActions = () -> {
            left.updateActions();
            right.updateActions();
            download.setEnabled(copyRequest(left, right).isPresent());
            upload.setEnabled(copyRequest(right, left).isPresent());
            drop.setVisible(right.endpoint instanceof SftpEndpoint.Local);
        };
        left.pane.files().getSelectionModel().addListSelectionListener(ignored -> updateActions.run());
        right.pane.files().getSelectionModel().addListSelectionListener(ignored -> updateActions.run());
        var picker = new SessionPicker(rightPicker, right, availableSessions, source);
        var sessionTimer = new Timer(200, ignored -> {
            left.refreshAvailability();
            right.refreshAvailability();
            picker.refresh();
            queue.cancelUnavailable();
            queueView.refresh();
            updateActions.run();
        });
        var timestampTimer = new Timer(30_000, ignored -> {
            left.pane.files().repaint();
            right.pane.files().repaint();
        });
        picker.refresh();
        var workflow = new SftpCopyWorkflow(transferService, queue, worker, SwingUtilities::invokeLater,
                (plan, from, to) -> review.show(dialog, plan, from, to), status::setText, () -> !closed);
        Consumer<SftpCopyWorkflow.Request> begin = workflow::prepare;
        download.addActionListener(ignored -> copyRequest(left, right).ifPresent(begin));
        upload.addActionListener(ignored -> copyRequest(right, left).ifPresent(begin));
        new SftpDownloadDrag<>(left.pane.files(), drop, () -> right.endpoint instanceof SftpEndpoint.Local
                ? copyRequest(left, right) : Optional.empty(), begin);
        left.pane.files().setDragEnabled(true);
        setPaneKeys(left, right, begin);
        setPaneKeys(right, left, begin);
        dialog.getRootPane().registerKeyboardAction(ignored -> requestClose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                if (initial.isPresent() && directory.get().filter(initial.get()::equals).isEmpty()) left.path.setText(".");
                left.load();
                right.load();
                sessionTimer.start();
                timestampTimer.start();
            }

            @Override public void windowClosing(WindowEvent event) { requestClose(); }

            @Override public void windowClosed(WindowEvent event) {
                sessionTimer.stop();
                timestampTimer.stop();
                closeAsync();
            }
        });
        updateActions.run();
        dialog.setVisible(true);
    }

    private static void setPaneKeys(Browser from, Browser to, Consumer<SftpCopyWorkflow.Request> begin) {
        JTable table = from.pane.files();
        table.setFocusTraversalKeysEnabled(false);
        bind(table, KeyEvent.VK_TAB, 0, "other-pane", () -> to.pane.files().requestFocusInWindow());
        bind(table, KeyEvent.VK_TAB, InputEvent.SHIFT_DOWN_MASK, "other-pane-reverse",
                () -> to.pane.files().requestFocusInWindow());
        bind(table, KeyEvent.VK_TAB, InputEvent.CTRL_DOWN_MASK, "next-control", table::transferFocus);
        bind(table, KeyEvent.VK_TAB, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK, "previous-control",
                table::transferFocusBackward);
        bind(table, KeyEvent.VK_F5, 0, "copy-to-other-pane", () -> copyRequest(from, to).ifPresent(begin));
    }

    private static void bind(JTable table, int key, int modifiers, String id, Runnable run) {
        table.getInputMap().put(KeyStroke.getKeyStroke(key, modifiers), id);
        table.getActionMap().put(id, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { run.run(); }
        });
    }

    private static Optional<SftpCopyWorkflow.Request> copyRequest(Browser from, Browser to) {
        var selection = from.pane.selection();
        if (selection.isEmpty()) return Optional.empty();
        return from.current().flatMap(source -> to.current().map(destination -> {
            BooleanSupplier sourceGuard = from.guard;
            BooleanSupplier destinationGuard = to.guard;
            return new SftpCopyWorkflow.Request(source.path(), destination.path(), selection, from.identity, to.identity,
                    () -> from.current().filter(listing -> listing.generation() == source.generation()).isPresent()
                            && to.current().filter(listing -> listing.generation() == destination.generation()).isPresent()
                            && from.pane.selection().equals(selection),
                    () -> sourceGuard.getAsBoolean() && destinationGuard.getAsBoolean(), sourceGuard, destinationGuard,
                    from.activity, to.activity, from.journal, to.journal,
                    location -> {
                        if (to.current().filter(view -> view.path().equals(location)).isPresent()) to.load();
                    });
        }));
    }
    public void onClosed(Runnable action) { onClosed = action; }

    public boolean hasPendingWork() { return queue != null && queue.hasPendingWork(); }

    public CompletionStage<Void> closeAsync() {
        if (!closed) {
            closed = true;
            worker.shutdownNow();
            if (window != null) window.dispose();
        }
        var result = queue == null ? CompletableFuture.<Void>completedFuture(null) : queue.closeAsync();
        result.thenRun(onClosed);
        return result;
    }

    private void requestClose() {
        if (hasPendingWork()) {
            Object[] choices = {"Cancel jobs and close", "Keep open"};
            if (ResizableOptionPane.showOptionDialog(window, "Cancel this dialog's pending transfers and close it?",
                    "Close SFTP", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) != 0) {
                return;
            }
        }
        closeAsync();
    }

    private static String localStart() { return Path.of(".").toAbsolutePath().normalize().toString(); }

    private static String endpointLabel(SshConnectionParameters parameters) {
        return parameters.username() + "@" + parameters.host() + ":" + parameters.port();
    }

    private static JLabel identityLabel(String value, SftpPaneAppearance appearance) {
        var label = new JLabel(value, appearance.icon(), SwingConstants.LEADING);
        label.putClientProperty("html.disable", true);
        return label;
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
        private Consumer<SftpTransferActivity> activity = ignored -> {};
        private Supplier<Consumer<SftpTransferActivity>> journal = () -> ignored -> {};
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
                if (observed.isPresent() && confirmDirectory(owner, this.identity, observed.get())
                        && isAvailable() && this.directory.get().equals(observed)) navigate(observed.get().path());
            });
        }

        void switchTo(String label, SftpEndpoint next, BooleanSupplier live,
                      Supplier<Optional<SessionCurrentDirectory>> observed, Consumer<SftpTransferActivity> activity,
                      Supplier<Consumer<SftpTransferActivity>> journal) {
            identity = label;
            endpoint = next;
            guard = live;
            directory = observed;
            this.activity = activity;
            this.journal = journal;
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

    private final class SessionPicker {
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
                String activeKey = active.key();
                picker.setSelectedItem(choices.stream().filter(choice -> choice.key().equals(activeKey))
                        .findFirst().orElse(choices.getFirst()));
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
            browser.pane.setAppearance(choice.target() == null ? defaultAppearance.local() : choice.target().appearance());
            if (target == null) {
                browser.switchTo(LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty, ignored -> {}, () -> ignored -> {});
                return;
            }
            if (!target.current().getAsBoolean()) return;
            // Invalidate the previous rows before the authentication prompt starts its event loop.
            browser.switchTo(target.label(), null, () -> false, Optional::empty, ignored -> {}, () -> ignored -> {});
            var endpoint = target.resolve().apply(browser.owner);
            if (selected != choice || !target.current().getAsBoolean()) return;
            var remote = endpoint.orElse(null);
            if (remote == null) {
                picker.setSelectedIndex(0);
                return;
            }
            browser.switchTo(target.label(), remote, target.current(), () -> target.directory().apply(remote), target.activity(), target.journal());
        }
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

}
