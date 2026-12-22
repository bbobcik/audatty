package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.connection.SavedConnectionAdmission;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.DesktopChrome;
import cz.auderis.audatty.app.gui.session.SessionWorkspace;
import cz.auderis.audatty.app.gui.shell.DetachedSessionWindow;
import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.DisplaySetupMonitor;
import cz.auderis.audatty.app.gui.shell.MainWindowDisplayRefresh;
import cz.auderis.audatty.app.gui.shell.MainWindowShellPanel;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.DialogPlacementPreferences;
import cz.auderis.audatty.app.workspace.MainWindowPositions;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceLayout;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfileMigration;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import javax.swing.Action;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import org.slf4j.Logger;
import com.sun.jna.Platform;

/** Coordinates saved workspace slots, display changes, and persistent window placement. */
public final class DesktopWorkspaceLayouts {
    private static final long DISPLAY_SAMPLE_TIMEOUT_MILLIS = 1_000;

    public interface Desktop {
        SessionWorkspace sessions();
        UiLayoutSettings storedLayout();
        Set<DisplayId> positionDisplays();
        List<DisplayObservation> observedDisplays();
        CompletableFuture<List<DisplayObservation>> sampleDisplays(boolean fresh);
        MainWindowShellPanel shellPanel();
        DesktopChrome chrome();
        SessionOverviewWindow overview();
        Optional<ActiveSessionNode> selectedSession();
        Optional<String> savedReference(ActiveSessionNode session);
        SavedConnectionAdmission admission();
        Optional<ActiveSessionNode> review(JFrame frame, SavedConnectionAdmission.Target target);
        void sessionRoleChanged(ActiveSessionNode session);
        void activate(ActiveSessionNode session);
        boolean canDock(ActiveSessionNode session, DetachedSessionWindow window);
        void detach(ActiveSessionNode session, WindowPlacement placement);
        boolean canShowMain();
        boolean acceptsSessions();
        void exitFullScreen();
        void refreshActions();
        void recentsChanged(JFrame frame);
        void status(String text);
        List<String> expandedConnectionKeys(UiLayoutSettings fallback);
        String selectedConnectionKey();
        void problem(Component owner, String operation, String reason, String recovery);
        <T> T progress(JFrame owner, String operation, Callable<T> work) throws InterruptedException, ExecutionException;
    }

    private final JFrame mainFrame;
    private final MainWindowDisplayRefresh mainWindowDisplayRefresh;
    private final Supplier<DisplaySetup> displaySampler;
    private final Desktop desktop;
    private final Logger log;
    private WindowPlacementSupport mainWindowPlacement;
    private NamedWorkspaceDesktop namedWorkspaces;
    private AnonymousWorkspaceState anonymousWorkspace;
    private DialogPlacementPreferences dialogPlacements;
    private DesktopMainWindowPositions mainWindowPositions;
    private Map<UUID, ActiveSessionNode> workspaceSlots = Map.of();
    private DisplaySetupMonitor displaySetupMonitor;
    private WindowPlacement overviewPlacement;
    private record DisplayChange(DisplaySetup previous, DisplaySetup current,
                                 CompletableFuture<List<DisplayObservation>> inventory) {}
    private DisplayChange pendingDisplayChange;

    private final WorkspaceArrangementController arrangements = new WorkspaceArrangementController(new WorkspaceArrangementController.Effects() {
        @Override public DisplaySetup sample() { return displaySampler.get(); }
        @Override public WorkspaceArrangement capture() { return captureWorkspaceArrangement(); }
        @Override public void apply(WorkspaceArrangement arrangement, boolean showMain, boolean selectMain) {
            desktop.exitFullScreen();
            applyWorkspaceShell(mainFrame, arrangement.shell());
        }
        @Override public void captureDialogs(DisplaySetup setup, boolean immediate) { dialogPlacements.captureStable(setup, immediate); }
        @Override public void changeDialogs(DisplaySetup setup) { dialogPlacements.changeSetup(setup); }
        @Override public void recoverDialogs() { dialogPlacements.recoverStableSetup(); }
        @Override public void saveAnonymous(DisplaySetup setup, WorkspaceArrangement.Shell shell) { anonymousWorkspace.save(setup, shell); }
        @Override public WorkspaceArrangement.Shell anonymousShell(DisplaySetup setup, WorkspaceArrangement.Shell fallback) {
            return anonymousWorkspace.shell(setup, fallback);
        }
        @Override public boolean hasAnonymousShell(DisplaySetup setup) { return anonymousWorkspace.hasExactShell(setup); }
        @Override public boolean acceptsSaves() { return desktop.acceptsSessions(); }
        @Override public boolean resetWindows() { return recoverWindowPositions(); }
        @Override public DisplaySetup stableSetupForCapture() {
            return mainFrame.isShowing() && pendingDisplayChange == null && displaySetupMonitor.settled()
                    ? displaySetupMonitor.stableSetup().orElse(null) : null;
        }
        @Override public Map<UUID, ActiveSessionNode> liveSlots() { return liveWorkspaceSlots(); }
        @Override public List<ActiveSessionNode> sessions() { return List.copyOf(desktop.sessions().sessions()); }
        @Override public boolean live(ActiveSessionNode session) { return desktop.sessions().contains(session) && !session.isRetiring(); }
        @Override public DetachedSessionWindow detached(ActiveSessionNode session) { return desktop.sessions().detachedWindow(session).orElse(null); }
        @Override public boolean canDock(ActiveSessionNode session, DetachedSessionWindow window) { return desktop.canDock(session, window); }
        @Override public void recover(DetachedSessionWindow window) { WindowPlacementSupport.recover(window); }
        @Override public void restore(DetachedSessionWindow window, WindowPlacement placement) { window.restore(placement); }
        @Override public void detach(ActiveSessionNode session, WindowPlacement placement) { desktop.detach(session, placement); }
        @Override public void park(ActiveSessionNode session, DetachedSessionWindow window) { desktop.sessions().park(session, window); }
        @Override public boolean canShowMain() { return desktop.canShowMain(); }
        @Override public void showMain(ActiveSessionNode session, boolean select) {
            if (select) desktop.activate(session); else desktop.sessions().mount(session, false);
        }
        @Override public void refresh() { desktop.refreshActions(); }
    });

    public DesktopWorkspaceLayouts(Path directory, JFrame frame, Supplier<DisplaySetup> sampler,
                                   UiLayoutSettings initialLayout, Desktop desktop, Logger log) {
        this.mainFrame = frame;
        this.mainWindowDisplayRefresh = new MainWindowDisplayRefresh(frame);
        this.displaySampler = sampler;
        this.desktop = desktop;
        this.log = log;
        this.overviewPlacement = initialLayout.overviewWindowPlacement();
        loadStores(directory, frame, initialLayout);
    }

    public void start(UiLayoutSettings layoutSettings) {
        mainWindowPlacement = new WindowPlacementSupport(mainFrame);
        mainWindowPlacement.restore(layoutSettings.mainWindowPlacement(),
                new Dimension(layoutSettings.mainWindowWidth(), layoutSettings.mainWindowHeight()));
        var initialSetup = displaySampler.get();
        var initialArrangement = anonymousWorkspace.shell(initialSetup, null);
        if (initialArrangement != null) applyWorkspaceShell(mainFrame, initialArrangement);
        displaySetupMonitor = new DisplaySetupMonitor(initialSetup, this::switchDisplaySetup, this::restoreStableDisplaySetup, displaySampler);
        displaySetupMonitor.start(() -> captureStableWorkspace(false));
        installWindowRecoveryShortcut(mainFrame);
    }

    public void captureAndStop() {
        captureStableWorkspace(true);
        stopMonitoring();
    }

    public void stopMonitoring() {
        if (displaySetupMonitor != null) displaySetupMonitor.stop();
        pendingDisplayChange = null;
    }

    public CompletableFuture<Void> writes() {
        var positionWrites = mainWindowPositions == null ? CompletableFuture.completedFuture(null) : mainWindowPositions.writes();
        return CompletableFuture.allOf(anonymousWorkspace.writes(), dialogPlacements.writes(), positionWrites);
    }

    public CompletableFuture<List<DisplayObservation>> startupDisplayInventory() {
        return canRestorePosition(displaySetupMonitor.stableSetup().orElse(null))
                ? sampleDisplays(false) : CompletableFuture.completedFuture(List.of());
    }

    public void restoreStartupPosition(List<DisplayObservation> inventory) {
        var setup = displaySetupMonitor.stableSetup().orElse(null);
        if (!mainFrame.isShowing() && !inventory.isEmpty() && setup != null && pendingDisplayChange == null
                && canRestorePosition(setup) && displaySetupMonitor.settled() && setup.equals(displaySampler.get())) {
            mainWindowPositions.restore(mainWindowPlacement, setup, inventory);
        }
    }

    private boolean canRestorePosition(DisplaySetup setup) {
        return setup != null && mainWindowPositions != null && mainWindowPositions.canRestore()
                && !arrangements.hasExactArrangement(setup);
    }

    private CompletableFuture<List<DisplayObservation>> sampleDisplays(boolean fresh) {
        return desktop.sampleDisplays(fresh).completeOnTimeout(List.of(), DISPLAY_SAMPLE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
    }

    public boolean hasActiveProfile() {
        return arrangements.profile() != null;
    }

    public WindowPlacement overviewPlacement() {
        return overviewPlacement;
    }

    public void place(Window dialog, DialogPlacementPreferences.Type type) {
        dialogPlacements.show(dialog, type);
    }

    public void choose(JFrame frame, boolean manage) {
        namedWorkspaces.choose(frame, manage);
    }

    private SessionWorkspace sessions() {
        return desktop.sessions();
    }

    private void loadStores(Path directory, JFrame frame, UiLayoutSettings initialLayout) {
        var mapper = new SettingsJsonMapper();
        namedWorkspaces = new NamedWorkspaceDesktop(new WorkspaceProfiles(directory, mapper), new NamedWorkspaceDesktop.Access() {
            @Override public <T> T progress(JFrame owner, String operation, java.util.concurrent.Callable<T> work)
                    throws InterruptedException, java.util.concurrent.ExecutionException {
                return desktop.progress(owner, operation, work);
            }
            @Override public void problem(JFrame owner, String operation, String reason, String recovery) {
                desktop.problem(owner, operation, reason, recovery);
            }
            @Override public boolean acceptsSessions() { return desktop.acceptsSessions(); }
            @Override public void changed(JFrame owner) {
                desktop.recentsChanged(owner);
            }
            @Override public void open(JFrame owner, WorkspaceProfile profile) { openWorkspace(owner, profile, true); }
            @Override public void renamed(WorkspaceProfile oldProfile, WorkspaceProfile renamed) { arrangements.acknowledge(oldProfile, renamed); }
            @Override public void deleted(WorkspaceProfile profile) {
                if (arrangements.profile() != null && arrangements.profile().id().equals(profile.id())) {
                    arrangements.activate(null);
                    workspaceSlots = Map.of();
                    arrangements.clearPlacement(false);
                }
            }
        });
        anonymousWorkspace = new AnonymousWorkspaceState(new AnonymousWorkspaceLayouts(directory, mapper),
                WorkspaceArrangement.Shell.from(initialLayout),
                () -> desktop.problem(frame, "Restore window positions", "ANONYMOUS_LAYOUT_READ_FAILED",
                        "Check anonymous-workspace-layouts-v1.json in the Audatty directory. Audatty opened with default positions."),
                () -> {
                    String guidance = OperationDiagnostics.report(log, "Remember window positions", "ANONYMOUS_LAYOUT_WRITE_FAILED",
                            "Window positions could not be saved. Check the Audatty directory permissions, then move a window to retry.");
                    SwingUtilities.invokeLater(() -> desktop.status(guidance));
                });
        dialogPlacements = new DialogPlacementPreferences(directory, mapper, guidance -> desktop.status(
                OperationDiagnostics.report(log, "Remember dialog positions", "DIALOG_PLACEMENT_WRITE_FAILED", guidance)));
        if (Platform.isWindows()) {
            mainWindowPositions = new DesktopMainWindowPositions(frame, new MainWindowPositions(directory, mapper),
                    desktop::positionDisplays,
                    () -> desktop.problem(frame, "Restore remembered position", "DISPLAY_POSITION_READ_FAILED",
                            "Check main-window-display-positions-v1.json in the Audatty directory. Audatty will use workspace placement."),
                    () -> desktop.status(OperationDiagnostics.report(log, "Remember main-window position", "DISPLAY_POSITION_WRITE_FAILED",
                            "The position could not be saved. Check the Audatty directory permissions, then move the window to retry.")));
        }
        namedWorkspaces.loadInitial(frame);
        anonymousWorkspace.load();
        try {
            dialogPlacements.load();
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> desktop.problem(frame, "Restore dialog positions", "DIALOG_PLACEMENT_READ_FAILED",
                    "Check dialog-placement-v1.json in the Audatty directory. Dialogs will use their preferred size."));
        }
    }

    public List<Action> recentActions(JFrame frame, BiFunction<String, Runnable, Action> action) {
        return namedWorkspaces.document().startupProfiles().stream()
                .map(profile -> action.apply(profile.name(), () -> namedWorkspaces.load(frame, document ->
                        document.profiles().stream().filter(current -> current.id().equals(profile.id())).findFirst()
                                .ifPresent(current -> openWorkspace(frame, current, true))))).toList();
    }

    public void saveWorkspace(JFrame frame) {
        var active = arrangements.profile();
        if (active != null) {
            runWhenDisplaySettles(() -> {
                if (arrangements.profile() != active) return;
                var setup = displaySetupMonitor.stableSetup().orElseThrow();
                var saved = arrangements.prepareSave(setup, captureWorkspaceArrangement());
                if (!DisplaySetup.current().filter(setup::equals).isPresent()) {
                    arrangements.saveWhenSettled(false, () -> saveWorkspace(frame));
                    return;
                }
                if (namedWorkspaces.write(frame, active, saved)) arrangements.acknowledge(active, saved);
            });
            return;
        }
        saveWorkspaceAs(frame);
    }

    /** Captures the current sessions under a name the user chooses. A loaded profile stays loaded and unchanged. */
    public void saveWorkspaceAs(JFrame frame) {
        var candidates = new ArrayList<WorkspaceLayoutDialog.ProposedSlot>();
        var omitted = new ArrayList<String>();
        for (var session : sessions().sessions().stream().sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal)).toList()) {
            var profile = desktop.savedReference(session);
            if (profile.isEmpty() || candidates.size() == WorkspaceLayout.MAX_SLOTS) {
                omitted.add(session.displayLabel() + " · no unique saved connection or workspace slot limit reached");
                continue;
            }
            var placement = sessions().detachedPlacement(session);
            if (placement.isEmpty() && sessions().detachedWindow(session).isPresent()) {
                omitted.add(session.displayLabel() + " · window placement is unavailable");
                continue;
            }
            String label = session.roleLabel().isBlank() ? defaultWorkspaceRole(session) : session.roleLabel();
            candidates.add(new WorkspaceLayoutDialog.ProposedSlot(session.id(), session.displayLabel(), label,
                    profile.get(), placement.orElse(null)));
        }
        if (candidates.isEmpty()) {
            ResizableOptionPane.showMessageDialog(frame, "Open a saved connection before saving a workspace.",
                    "Save Workspace", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String mainId = desktop.selectedSession().map(session -> session.id()).orElse("");
        while (desktop.acceptsSessions()) {
            var proposal = WorkspaceLayoutDialog.editProfile(frame, candidates, omitted, mainId, currentUiLayoutSettings(frame));
            if (proposal.isEmpty()) return;
            var prepared = proposal.get();
            var profile = WorkspaceProfileMigration.fromLayout(prepared.named().name(), prepared.named().layout());
            var document = namedWorkspaces.read(frame);
            if (document.isEmpty()) return;
            var replacement = document.get().profiles().stream().filter(prior -> prior.name().equals(profile.name())).findFirst();
            if (arrangements.profile() != null && replacement.filter(prior -> prior.id().equals(arrangements.profile().id())).isPresent()) {
                desktop.problem(frame, "Save workspace as", "WORKSPACE_NAME_IN_USE",
                        "Use a different name, or choose Save Workspace to update the loaded layout.");
                continue;
            }
            var geometry = prepared.includeLayout() ? profile.fallback() : null;
            var save = new WorkspaceProfile(replacement.map(WorkspaceProfile::id).orElse(profile.id()), profile.name(), profile.slots(),
                    List.of(), geometry);
            switch (WorkspaceLayoutDialog.reviewProfile(frame, save, replacement)) {
                case CANCEL -> { return; }
                case NEW_NAME -> { }
                case SAVE -> {
                    if (prepared.includeLayout()) {
                        runWhenDisplaySettles(() -> saveNewArrangement(frame, replacement.orElse(null), save, candidates));
                    } else {
                        namedWorkspaces.write(frame, replacement.orElse(null), save);
                    }
                    return;
                }
            }
        }
    }

    private void runWhenDisplaySettles(Runnable save) {
        arrangements.saveWhenSettled(pendingDisplayChange == null && displaySetupMonitor.settled()
                && DisplaySetup.current().equals(displaySetupMonitor.stableSetup()), save);
    }

    private void saveNewArrangement(JFrame frame, WorkspaceProfile expected, WorkspaceProfile profile,
                                    List<WorkspaceLayoutDialog.ProposedSlot> candidates) {
        var setup = displaySetupMonitor.stableSetup().orElseThrow();
        var positions = new LinkedHashMap<UUID, WorkspaceArrangement.SlotPlacement>();
        UUID main = null;
        var selected = desktop.selectedSession().orElse(null);
        for (int index = 0; index < candidates.size(); index++) {
            var slot = profile.slots().get(index);
            var live = sessions().findSession(candidates.get(index).id()).orElse(null);
            if (live == null || live.isRetiring()) continue;
            var placement = sessions().detachedPlacement(live);
            if (placement.isEmpty() && sessions().detachedWindow(live).isPresent()) continue;
            positions.put(slot.id(), new WorkspaceArrangement.SlotPlacement(placement.orElse(null)));
            if (live == selected && placement.isEmpty()) main = slot.id();
        }
        var current = new WorkspaceArrangement(WorkspaceArrangement.Shell.from(currentUiLayoutSettings(frame)), main, positions);
        if (!DisplaySetup.current().filter(setup::equals).isPresent()) {
            arrangements.saveWhenSettled(false, () -> saveNewArrangement(frame, expected, profile, candidates));
            return;
        }
        namedWorkspaces.write(frame, expected, new WorkspaceProfile(profile.id(), profile.name(), profile.slots(),
                List.of(new WorkspaceProfile.Variant(setup, current)), current));
    }

    private static String defaultWorkspaceRole(ActiveSessionNode session) {
        String title = session.title().codePoints().filter(code -> !Character.isISOControl(code))
                .limit(20).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip();
        return (title.isBlank() ? "Session" : title) + " #" + session.ordinal();
    }

    public void reviewSavedWorkspace(JFrame frame, String name) {
        namedWorkspaces.load(frame, document -> {
            var profile = document.profiles().stream().filter(candidate -> candidate.name().equals(name)).findFirst();
            if (profile.isPresent()) openWorkspace(frame, profile.get(), true);
            else desktop.problem(frame, "Open workspace", "WORKSPACE_UNAVAILABLE",
                    "Open Workspace Profiles to select an existing workspace.");
        });
    }

    public void openWorkspace(JFrame frame, WorkspaceProfile profile, boolean recordRecent) {
        if (!WorkspaceLayoutDialog.reviewRestore(frame, profile) || !desktop.acceptsSessions()) return;
        boolean hadLiveContext = sessions().committedSession().isPresent() || desktop.selectedSession().isPresent();
        var opened = new LinkedHashMap<UUID, ActiveSessionNode>();
        var outcomes = new ArrayList<String>();
        for (var slot : profile.slots()) {
            if (!desktop.acceptsSessions()) return;
            var intent = ConnectionOpenIntent.parse(slot.reference());
            var decision = desktop.admission().resolve(intent.profile(), desktop::acceptsSessions);
            if (decision.status() != SavedConnectionAdmission.Status.CURRENT) {
                outcomes.add(slot.role() + " · profile unavailable. Refresh its source or use a current saved profile.");
                continue;
            }
            var target = decision.target().orElseThrow();
            var admitted = desktop.review(frame, target);
            if (admitted.isEmpty()) {
                boolean current = desktop.admission().revalidate(target) == SavedConnectionAdmission.Status.CURRENT;
                outcomes.add(slot.role() + (current ? " · connection skipped after review." : " · profile changed during review."));
                continue;
            }
            var session = admitted.get();
            session.setRoleLabel(slot.role());
            desktop.sessionRoleChanged(session);
            opened.put(slot.id(), session);
            outcomes.add(slot.role() + " · opened " + session.displayLabel());
        }
        if (!opened.isEmpty()) {
            captureStableWorkspace(true);
            arrangements.activate(profile);
            workspaceSlots = arrangements.profile() == null ? Map.of() : Map.copyOf(opened);
            arrangements.clearPlacement(true);
            var setup = displaySetupMonitor.stableSetup().orElse(null);
            var destination = arrangements.destination(setup, null);
            if (destination != null) arrangements.apply(destination, !hadLiveContext, !hadLiveContext);
            if (!hadLiveContext && sessions().committedSession().isEmpty() && desktop.selectedSession().isEmpty()) {
                opened.values().stream().filter(session -> !session.isRetiring() && sessions().detachedWindow(session).isEmpty())
                        .findFirst().ifPresent(session -> desktop.activate(session));
            }
            if (recordRecent) namedWorkspaces.recordOpened(frame, profile);
        }
        WorkspaceLayoutDialog.showRestoreResult(frame, outcomes);
    }

    private Map<UUID, ActiveSessionNode> liveWorkspaceSlots() {
        if (arrangements.profile() != null) return workspaceSlots;
        var live = new LinkedHashMap<UUID, ActiveSessionNode>();
        for (var session : sessions().sessions()) live.put(UUID.fromString(session.id()), session);
        return live;
    }

    private WorkspaceArrangement captureWorkspaceArrangement() {
        var shell = WorkspaceArrangement.Shell.from(currentUiLayoutSettings(mainFrame));
        var slots = new LinkedHashMap<UUID, WorkspaceArrangement.SlotPlacement>();
        var profile = arrangements.profile();
        var baseline = profile == null ? null : arrangements.captureBaseline(displaySetupMonitor.stableSetup().orElse(null));
        if (baseline != null) slots.putAll(baseline.slots());
        UUID main = null;
        var active = desktop.selectedSession().orElse(null);
        for (var entry : liveWorkspaceSlots().entrySet()) {
            var session = entry.getValue();
            if (!sessions().contains(session) || session.isRetiring()) continue;
            var detached = sessions().detachedPlacement(session);
            if (detached.isEmpty() && sessions().detachedWindow(session).isPresent()) continue;
            slots.put(entry.getKey(), new WorkspaceArrangement.SlotPlacement(detached.orElse(null)));
            if (session == active && detached.isEmpty()) main = entry.getKey();
        }
        if (main == null && baseline != null && baseline.mainSlot() != null && !workspaceSlots.containsKey(baseline.mainSlot())) {
            main = baseline.mainSlot();
        }
        return new WorkspaceArrangement(shell, main, slots);
    }

    private void captureStableWorkspace(boolean immediate) {
        if (!mainFrame.isShowing() || !displaySetupMonitor.settled()) return;
        if (pendingDisplayChange != null) {
            if (!immediate) applyPendingDisplayChange();
            return;
        }
        var setup = displaySetupMonitor.stableSetup().orElseThrow();
        if (mainWindowPositions != null && setup.equals(displaySampler.get())) {
            mainWindowPositions.capture(setup, desktop.observedDisplays());
        }
        arrangements.captureStable(setup, immediate);
    }

    private void switchDisplaySetup(DisplaySetup previous, DisplaySetup current) {
        var outgoing = pendingDisplayChange == null ? previous : pendingDisplayChange.previous();
        if (current.equals(outgoing)) {
            pendingDisplayChange = null;
            restoreStableDisplaySetup();
            return;
        }
        var inventory = canRestorePosition(current) ? sampleDisplays(true) : CompletableFuture.<List<DisplayObservation>>completedFuture(List.of());
        var change = new DisplayChange(outgoing, current, inventory);
        pendingDisplayChange = change;
        if (inventory.isDone()) {
            applyPendingDisplayChange();
        } else {
            inventory.thenRunAsync(() -> {
                if (pendingDisplayChange == change) applyPendingDisplayChange();
            }, SwingUtilities::invokeLater);
        }
    }

    private void applyPendingDisplayChange() {
        var change = pendingDisplayChange;
        if (change == null || !change.inventory().isDone() || !displaySetupMonitor.settled()
                || !change.current().equals(displaySampler.get())) return;
        pendingDisplayChange = null;
        var inventory = change.inventory().join();
        boolean remembered = canRestorePosition(change.current());
        if (mainWindowPositions != null) mainWindowPositions.rebaseline();
        arrangements.switchSetup(change.previous(), change.current());
        if (remembered && !inventory.isEmpty()) mainWindowPositions.restore(mainWindowPlacement, change.current(), inventory);
        mainWindowDisplayRefresh.schedule();
    }

    private void restoreStableDisplaySetup() {
        if (pendingDisplayChange != null) {
            applyPendingDisplayChange();
            return;
        }
        if (mainWindowPositions != null) mainWindowPositions.rebaseline();
        arrangements.recoverStableSetup();
        mainWindowDisplayRefresh.schedule();
    }

    private void installWindowRecoveryShortcut(JFrame frame) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        java.awt.KeyEventDispatcher shortcut = event -> {
            int modifiers = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;
            if (event.getKeyCode() != KeyEvent.VK_F12 || event.getModifiersEx() != modifiers
                    || !ownsWindow(focus.getFocusedWindow())) return false;
            if (event.getID() == KeyEvent.KEY_PRESSED) resetWindowPositions();
            return true;
        };
        focus.addKeyEventDispatcher(shortcut);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { focus.removeKeyEventDispatcher(shortcut); }
        });
    }

    private boolean ownsWindow(Window window) {
        for (var owner = window; owner != null; owner = owner.getOwner()) {
            var candidate = owner;
            if (candidate == mainFrame || sessions().sessions().stream().anyMatch(session ->
                    sessions().detachedWindow(session).orElse(null) == candidate)) return true;
        }
        return false;
    }

    public void resetWindowPositions() {
        arrangements.resetWindowPositions();
    }

    private boolean recoverWindowPositions() {
        desktop.exitFullScreen();
        if (DisplaySetup.current().isEmpty()) return false;
        if (mainWindowPositions != null) mainWindowPositions.rebaseline();
        for (var window : Window.getWindows()) {
            if (window.isShowing() && (ownsWindow(window) || dialogPlacements.manages(window)) && (window instanceof JFrame || window instanceof javax.swing.JDialog)) {
                WindowPlacementSupport.recover(window);
            }
        }
        return true;
    }

    private void applyWorkspaceShell(JFrame frame, WorkspaceArrangement.Shell shell) {
        desktop.chrome().restore(shell.chrome(), shell.beforeCompact());
        desktop.shellPanel().setExpandedDividerLocation(shell.divider());
        if (shell.main() != null) {
            if (mainWindowPositions != null) mainWindowPositions.rebaseline();
            frame.setLocationByPlatform(false);
            mainWindowPlacement.restore(shell.main(), frame.getSize());
        }
        if (shell.overview() != null) {
            overviewPlacement = shell.overview();
            var overview = desktop.overview();
            if (overview != null) overview.setPlacement(overviewPlacement);
        }
    }

    public UiLayoutSettings uiLayoutSettingsForPersistence(JFrame frame) {
        var layout = currentUiLayoutSettings(frame);
        if (arrangements.profile() == null && pendingDisplayChange == null && displaySetupMonitor != null && displaySetupMonitor.settled()
                && DisplaySetup.current().equals(displaySetupMonitor.stableSetup())) return layout;
        var shell = anonymousWorkspace.fallback();
        var stored = desktop.storedLayout();
        return new UiLayoutSettings(stored.mainWindowWidth(), stored.mainWindowHeight(), shell.divider(),
                layout.rememberConnectionTreeExpansion(), layout.expandedConnectionNodeKeys(), layout.selectedConnectionNodeKey(),
                layout.showFirstOpenSshAliasOnly(), shell.chrome(), shell.beforeCompact(), shell.main(), shell.overview());
    }

    public UiLayoutSettings currentUiLayoutSettings(JFrame frame) {
        UiLayoutSettings fallback = desktop.storedLayout();
        WindowPlacement main = mainWindowPlacement == null ? fallback.mainWindowPlacement()
                : mainWindowPlacement.snapshot().orElse(fallback.mainWindowPlacement());
        var sessionOverview = desktop.overview();
        WindowPlacement overview = sessionOverview == null ? overviewPlacement
                : sessionOverview.placement().orElse(overviewPlacement);
        int width = main != null ? main.width() : frame == null || frame.getWidth() <= 0 ? fallback.mainWindowWidth() : frame.getWidth();
        int height = main != null ? main.height() : frame == null || frame.getHeight() <= 0 ? fallback.mainWindowHeight() : frame.getHeight();
        var shellPanel = desktop.shellPanel();
        int dividerLocation = shellPanel == null || shellPanel.expandedDividerLocation() <= 0
                ? fallback.connectionManagerDividerLocation()
                : shellPanel.expandedDividerLocation();
        List<String> expandedKeys = desktop.expandedConnectionKeys(fallback);
        return new UiLayoutSettings(
                width,
                height,
                dividerLocation,
                fallback.rememberConnectionTreeExpansion(),
                expandedKeys,
                desktop.selectedConnectionKey(),
                fallback.showFirstOpenSshAliasOnly(),
                shellPanel == null ? fallback.chromeVisibility() : shellPanel.chromeVisibility(),
                desktop.chrome().beforeCompact(),
                main,
                overview);
    }

}
