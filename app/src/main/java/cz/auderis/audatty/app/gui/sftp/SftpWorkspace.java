package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.settings.SftpNavigationPreferences.EndpointKey;
import cz.auderis.audatty.settings.SftpNavigationPreferences.Location;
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
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

import static cz.auderis.audatty.app.gui.sftp.SftpNavigation.Side.*;

@Slf4j
final class SftpWorkspace {
    private static final String LOCAL = "Local";
    private final SftpPaneAppearance defaultAppearance;
    private final ExecutorService worker = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
            .name("audatty-sftp-ui-", 0).factory());
    private final SftpCopyQueue queue;
    private final JPanel content;
    private final JPanel leftPanel;
    private final JPanel rightPanel;
    private final SftpBrowser left;
    private final SftpBrowser right;
    private final Timer sessionTimer;
    private final Timer timestampTimer;
    private final Opening opening;
    private final SftpNavigation navigation;
    private final SftpFileActions fileActions;
    private final SftpFileViewer fileViewer;
    private final JLabel fileOperationStatus = SftpBrowser.statusLabel();
    private final JButton fileOperationDetails = new JButton("Result details");
    private final JButton completionNotice = new JButton();
    private String lastFileOperationDetails;
    private final JToggleButton linkBrowsing = new JToggleButton("Link browsing");
    private SftpNavigation.Catalog navigationCatalog = SftpNavigation.Catalog.transientCatalog();
    private Runnable onClosed = () -> {};
    private Runnable onClosing = () -> {};
    private Consumer<String> onCompletion = ignored -> {};
    private Runnable onNoticeChanged = () -> {};
    private Runnable updateActions = () -> {};
    private boolean started;
    private volatile boolean closed;
    private boolean restoreFocusOnClose;
    private CompletableFuture<Void> closeCompletion;
    private int interactions;

    SftpWorkspace(Opening opening, SftpTransferService transferService) {
        this.opening = opening;
        defaultAppearance = opening.defaultAppearance();
        var source = opening.source();
        var identity = opening.identity();
        var appearance = opening.appearance();
        var initial = opening.initial();
        var directory = opening.directory();
        var remote = new SftpEndpoint.Remote(opening.parameters(), source == null ? null : source.expectedFingerprint());
        left = new SftpBrowser(this::owner, identity, remote,
                source == null ? () -> true : source.current(), directory, initial.map(SessionCurrentDirectory::path).orElse("."),
                transferService, worker, () -> closed, () -> updateActions.run(), log);
        right = new SftpBrowser(this::owner, LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty, SftpBrowser.localStart(),
                transferService, worker, () -> closed, () -> updateActions.run(), log);
        navigation = new SftpNavigation((side, path, cause) -> browser(side).navigate(path, cause),
                side -> browser(side).cancelLinkedNavigation());
        fileViewer = new SftpFileViewer(this, transferService, worker, log);
        var notices = new SftpCompletionNotice(System::nanoTime, this::operationCompleted);
        fileActions = new SftpFileActions(this, transferService, worker, log, fileViewer, notices);
        left.fileActions.addActionListener(ignored -> fileActions.showMenu(left));
        right.fileActions.addActionListener(ignored -> fileActions.showMenu(right));
        right.setEndpointKey(EndpointKey.local());
        installNavigation(left, LEFT);
        installNavigation(right, RIGHT);
        var rightPicker = new JComboBox<RightChoice>();
        rightPicker.setPrototypeDisplayValue(new RightChoice("sample", "Example profile #10 · user@host", null));

        var drop = new JLabel("Drop here to review a download", JLabel.CENTER);
        drop.setBorder(BorderFactory.createEtchedBorder());
        var download = new JButton("Copy →");
        var upload = new JButton("← Copy");
        var status = SftpBrowser.statusLabel();
        left.setActivity(opening.activity() == null ? ignored -> {} : opening.activity());
        if (source != null) left.setJournal(source.journal());
        var queueViewRef = new AtomicReference<SftpQueueView>();
        queue = new SftpCopyQueue(transferService, worker, () -> {
            var view = queueViewRef.get();
            if (!closed && view != null) view.refresh();
        }, notices);
        var review = new SftpCopyReview(transferService, worker);
        var queueView = new SftpQueueView(this::owner, queue, entry ->
                queue.prepareRetry(entry.id).whenComplete((plan, failure) -> SwingUtilities.invokeLater(() -> {
                    if (closed) return;
                    if (failure != null) {
                        status.setText(OperationDiagnostics.forFailure(log, "Prepare SFTP retry", failure,
                                "The copy could not be prepared again. Check the endpoints and try a new copy."));
                    } else {
                        interact(() -> review.show(owner(), plan, entry.target.source(), entry.target.destination())).ifPresent(approval -> {
                            if (!closed && entry.target.current().getAsBoolean()) queue.enqueue(plan, approval, entry.target);
                        });
                    }
                })));
        queueViewRef.set(queueView);

        leftPanel = left.pane.panel(identityLabel(identity, appearance), "Left", left.path, left.refresh, left.up, left.open,
                left.terminalDirectory, left.status, null, download, left.protocol, left.back, left.forward, left.bookmarks, left.fileActions);
        rightPanel = right.pane.panel(source == null ? identityLabel(LOCAL, defaultAppearance.local()) : rightPicker, "Right",
                right.path, right.refresh, right.up, right.open, right.terminalDirectory, right.status,
                drop, upload, right.protocol, right.back, right.forward, right.bookmarks, right.fileActions);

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
        split.setOpaque(false);
        content = new JPanel(new MigLayout("insets 12, fill, hidemode 3", "[grow,fill]", "[grow,fill][][][]"));
        content.add(split, "wrap");
        content.add(queueView.panel, "growx, wrap");
        fileOperationStatus.setVisible(false);
        fileOperationDetails.setVisible(false);
        fileOperationDetails.addActionListener(ignored -> interact(() -> {
            if (lastFileOperationDetails != null) ResizableOptionPane.showMessageDialog(owner(),
                    SftpFileActions.details(lastFileOperationDetails), "SFTP File Operation", JOptionPane.INFORMATION_MESSAGE);
            return null;
        }));
        content.add(fileOperationStatus, "split 2, growx, wmin 0");
        content.add(fileOperationDetails, "wrap");
        var close = new JButton("Close SFTP");
        close.addActionListener(ignored -> requestClose());
        linkBrowsing.addActionListener(ignored -> linkBrowsing.setSelected(navigation.setLinked(linkBrowsing.isSelected())));
        completionNotice.setVisible(false);
        completionNotice.addActionListener(ignored -> {
            completionNotice.setVisible(false);
            onNoticeChanged.run();
        });
        content.add(status, "split 5, growx, wmin 0");
        content.add(completionNotice);
        content.add(fileViewer.cancelButton);
        content.add(linkBrowsing);
        content.add(close, "alignx right");
        // Larger fonts or display scaling can need more than the usual width.
        content.setPreferredSize(new Dimension(Math.max(1050, content.getMinimumSize().width), 650));

        updateActions = () -> {
            left.updateActions();
            right.updateActions();
            download.setEnabled(copyRequest(left, right).isPresent());
            upload.setEnabled(copyRequest(right, left).isPresent());
            drop.setVisible(right.endpoint() instanceof SftpEndpoint.Local);
            updateNavigationActions();
        };
        left.pane.files().getSelectionModel().addListSelectionListener(ignored -> updateActions.run());
        right.pane.files().getSelectionModel().addListSelectionListener(ignored -> updateActions.run());
        var picker = new SessionPicker(rightPicker, right, opening.availableSessions(), source);
        sessionTimer = new Timer(200, ignored -> {
            left.refreshAvailability();
            right.refreshAvailability();
            picker.refresh();
            queue.cancelUnavailable();
            queueView.refresh();
            fileViewer.refresh();
            updateActions.run();
        });
        timestampTimer = new Timer(30_000, ignored -> {
            left.pane.files().repaint();
            right.pane.files().repaint();
        });
        picker.refresh();
        var workflow = new SftpCopyWorkflow(transferService, queue, worker, SwingUtilities::invokeLater,
                (plan, from, to) -> interact(() -> review.show(owner(), plan, from, to)), status::setText, () -> !closed);
        Consumer<SftpCopyWorkflow.Request> begin = workflow::prepare;
        download.addActionListener(ignored -> copyRequest(left, right).ifPresent(begin));
        upload.addActionListener(ignored -> copyRequest(right, left).ifPresent(begin));
        new SftpDownloadDrag<>(left.pane.files(), drop, () -> right.endpoint() instanceof SftpEndpoint.Local
                ? copyRequest(left, right) : Optional.empty(), begin);
        if (!java.awt.GraphicsEnvironment.isHeadless()) left.pane.files().setDragEnabled(true);
        setPaneKeys(left, right, begin);
        setPaneKeys(right, left, begin);
        bind(left.pane.files(), KeyEvent.VK_F3, 0, "view-remote-file", () -> fileViewer.view(left));
        bind(right.pane.files(), KeyEvent.VK_F3, 0, "view-remote-file", () -> fileViewer.view(right));
        content.registerKeyboardAction(ignored -> requestClose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        updateActions.run();
    }

    JComponent component() { return content; }
    SftpCopyQueue queue() { return queue; }
    boolean interactionOpen() { return interactions > 0; }
    boolean isClosed() { return closed; }
    boolean completionPending() { return completionNotice.isVisible(); }

    void noticeWith(Consumer<String> completion, Runnable changed) {
        onCompletion = completion;
        onNoticeChanged = changed;
    }

    private void operationCompleted(SftpCompletionNotice.Event event) {
        if (closed) return;
        String summary = event.summary();
        completionNotice.setText(summary);
        completionNotice.setToolTipText("Acknowledge this SFTP result");
        completionNotice.setVisible(true);
        onCompletion.accept(summary);
        onNoticeChanged.run();
    }
    boolean shouldRestoreFocusOnClose() { return restoreFocusOnClose; }

    void setOverlay(boolean overlay) {
        content.setOpaque(!overlay);
        leftPanel.setOpaque(!overlay);
        rightPanel.setOpaque(!overlay);
    }

    void applyReviewedDirectory(SessionCurrentDirectory directory) {
        if (opening.directory().get().filter(directory::equals).isPresent()) left.navigate(directory.path());
    }

    Window owner() {
        var mounted = SwingUtilities.getWindowAncestor(content);
        return mounted == null ? opening.owner() : mounted;
    }

    void start() {
        if (started || closed) return;
        started = true;
        var reviewed = opening.initial().filter(initial -> opening.directory().get().filter(initial::equals).isPresent());
        left.startListing(reviewed.map(SessionCurrentDirectory::path));
        right.startListing(Optional.empty());
        sessionTimer.start();
        timestampTimer.start();
    }

    void focusFiles() { left.pane.files().requestFocusInWindow(); }

    void configureNavigation(SftpNavigation.Catalog catalog, EndpointKey key) {
        navigationCatalog = catalog;
        left.setEndpointKey(key);
        updateNavigationActions();
    }

    private SftpBrowser browser(SftpNavigation.Side side) { return side == LEFT ? left : right; }

    private void installNavigation(SftpBrowser browser, SftpNavigation.Side side) {
        browser.observeNavigation((location, cause) -> {
            boolean linked = navigation.linked();
            navigation.committed(side, location, cause);
            if (linked && !navigation.linked()) browser.status.setText("The folder is outside the linked directories. Browsing is unlinked.");
            var key = browser.endpointKey();
            if (key != null) navigationCatalog.update().apply(value -> value.remember(new Location(key, location.path())), false);
        }, cause -> {
            navigation.failed(side, cause);
            updateNavigationActions();
        }, () -> {
            navigation.endpointChanged(side);
            updateNavigationActions();
        }, () -> Optional.ofNullable(browser.endpointKey()).flatMap(key -> navigationCatalog.read().get().last(key)).map(Location::path));
        browser.back.addActionListener(ignored -> navigation.back(side));
        browser.forward.addActionListener(ignored -> navigation.forward(side));
        browser.bookmarks.addActionListener(ignored -> new SftpBookmarkMenu(this, navigationCatalog, navigation, left, right).show(side));
    }

    private void updateNavigationActions() {
        for (var side : SftpNavigation.Side.values()) {
            var browser = browser(side);
            browser.back.setEnabled(browser.isAvailable() && navigation.canBack(side));
            browser.forward.setEnabled(browser.isAvailable() && navigation.canForward(side));
            browser.bookmarks.setEnabled(browser.endpointKey() != null);
        }
        linkBrowsing.setSelected(navigation.linked());
        linkBrowsing.setEnabled(navigation.linked() || left.current().isPresent() && right.current().isPresent());
    }

    void showFileOperationResult(String summary, String details) {
        lastFileOperationDetails = details;
        fileOperationStatus.setText(summary);
        fileOperationStatus.setVisible(true);
        fileOperationDetails.setVisible(details != null);
    }

    <T> T interact(Supplier<T> action) {
        interactions++;
        try {
            return action.get();
        } finally {
            interactions--;
        }
    }

    private static void setPaneKeys(SftpBrowser from, SftpBrowser to, Consumer<SftpCopyWorkflow.Request> begin) {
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

    private static Optional<SftpCopyWorkflow.Request> copyRequest(SftpBrowser from, SftpBrowser to) {
        var selection = from.pane.selection();
        if (selection.isEmpty()) return Optional.empty();
        return from.current().flatMap(source -> to.current().map(destination -> {
            BooleanSupplier sourceGuard = from.guard();
            BooleanSupplier destinationGuard = to.guard();
            return new SftpCopyWorkflow.Request(source.path(), destination.path(), selection, from.identity(), to.identity(),
                    () -> from.current().filter(listing -> listing.generation() == source.generation()).isPresent()
                            && to.current().filter(listing -> listing.generation() == destination.generation()).isPresent()
                            && from.pane.selection().equals(selection),
                    () -> sourceGuard.getAsBoolean() && destinationGuard.getAsBoolean(), sourceGuard, destinationGuard,
                    from.activity(), to.activity(), from.journal(), to.journal(),
                    location -> {
                        if (to.current().filter(view -> view.path().equals(location)).isPresent()) to.load();
                    });
        }));
    }
    void onClosed(Runnable action) { onClosed = action; }
    void onClosing(Runnable action) { onClosing = action; }

    boolean hasPendingWork() { return queue.hasPendingWork() || fileActions.busy(); }

    CompletionStage<Void> closeAsync() {
        if (closeCompletion != null) return closeCompletion;
        closed = true;
        sessionTimer.stop();
        timestampTimer.stop();
        fileViewer.close();
        worker.shutdownNow();
        var copyCleanup = queue.closeAsync().toCompletableFuture();
        if (worker.isTerminated()) closeCompletion = copyCleanup;
        else closeCompletion = CompletableFuture.allOf(copyCleanup, CompletableFuture.runAsync(worker::close))
                .thenRunAsync(() -> {}, SwingUtilities::invokeLater);
        onClosing.run();
        closeCompletion.thenRun(onClosed);
        return closeCompletion;
    }

    void requestClose() {
        if (closed || interactionOpen()) return;
        if (hasPendingWork()) {
            Object[] choices = {"Cancel jobs and close", "Keep open"};
            int choice = interact(() -> ResizableOptionPane.showOptionDialog(owner(), "Cancel this dialog's pending transfers and close it?",
                    "Close SFTP", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, choices, choices[1]));
            if (choice != 0) {
                return;
            }
        }
        restoreFocusOnClose = true;
        closeAsync();
    }

    record Opening(Window owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
                   Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
                   Supplier<List<SftpSessionTarget>> availableSessions, String identity, SftpPaneAppearance appearance,
                   SftpPaneAppearance defaultAppearance, Consumer<SftpTransferActivity> activity) {
        static Opening profile(Window owner, SshConnectionParameters parameters, String profile,
                               SftpPaneAppearance appearance, SftpPaneAppearance defaultAppearance,
                               Consumer<SftpTransferActivity> activity) {
            return new Opening(owner, parameters, Optional.empty(), Optional::empty, null, List::of,
                    profile + " · " + endpointLabel(parameters), appearance, defaultAppearance, activity);
        }

        static Opening session(Window owner, SshConnectionParameters parameters, Optional<SessionCurrentDirectory> initial,
                               Supplier<Optional<SessionCurrentDirectory>> directory, SftpSessionTarget source,
                               Supplier<List<SftpSessionTarget>> availableSessions, SftpPaneAppearance defaultAppearance,
                               Consumer<SftpTransferActivity> activity) {
            String label = source == null ? endpointLabel(parameters) : source.label();
            var appearance = source == null ? defaultAppearance : source.appearance();
            return new Opening(owner, parameters, initial, directory, source, availableSessions, label,
                    appearance, defaultAppearance, activity);
        }
    }

    private static String endpointLabel(SshConnectionParameters parameters) {
        return parameters.username() + "@" + parameters.host() + ":" + parameters.port();
    }

    private static JLabel identityLabel(String value, SftpPaneAppearance appearance) {
        var label = new JLabel(value, appearance.icon(), SwingConstants.LEADING);
        label.putClientProperty("html.disable", true);
        return label;
    }

    private record RightChoice(String key, String label, SftpSessionTarget target) {
        @Override public String toString() { return label; }
    }

    private final class SessionPicker {
        private final JComboBox<RightChoice> picker;
        private final SftpBrowser browser;
        private final Supplier<List<SftpSessionTarget>> available;
        private final SftpSessionTarget opening;
        private List<String> keys = List.of();
        private RightChoice selected = new RightChoice("", LOCAL, null);
        private boolean updating;

        SessionPicker(JComboBox<RightChoice> picker, SftpBrowser browser, Supplier<List<SftpSessionTarget>> available,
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
                browser.switchTo(LOCAL, new SftpEndpoint.Local(), () -> true, Optional::empty, ignored -> {}, () -> ignored -> {},
                        EndpointKey.local());
                return;
            }
            if (!target.current().getAsBoolean()) return;
            // Invalidate the previous rows before the authentication prompt starts its event loop.
            browser.switchTo(target.label(), null, () -> false, Optional::empty, ignored -> {}, () -> ignored -> {}, null);
            var endpoint = interact(() -> target.resolve().apply(browser.owner()));
            if (selected != choice || !target.current().getAsBoolean()) return;
            var remote = endpoint.orElse(null);
            if (remote == null) {
                picker.setSelectedIndex(0);
                return;
            }
            browser.switchTo(target.label(), remote, target.current(), () -> target.directory().apply(remote), target.activity(), target.journal(),
                    target.endpointKey());
        }
    }

}
