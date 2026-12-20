package cz.auderis.audatty.app.gui.workspace;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.workspace.AnonymousWorkspaceLayouts;
import cz.auderis.audatty.app.workspace.WorkspaceArrangement;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Owns anonymous desktop arrangements and their ordered persistence. */
public final class AnonymousWorkspaceState {
    private final AnonymousWorkspaceLayouts layouts;
    private final Runnable readFailure;
    private final Runnable writeFailure;
    private final Map<DisplaySetup, WorkspaceArrangement.Shell> shells = new HashMap<>();
    private WorkspaceArrangement.Shell fallback;
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);

    public AnonymousWorkspaceState(AnonymousWorkspaceLayouts layouts, WorkspaceArrangement.Shell fallback,
                            Runnable readFailure, Runnable writeFailure) {
        this.layouts = layouts;
        this.fallback = fallback;
        this.readFailure = readFailure;
        this.writeFailure = writeFailure;
    }

    public void load() {
        try {
            var saved = layouts.read();
            for (var entry : saved.layouts()) shells.put(entry.setup(), entry.shell());
            fallback = saved.forStartup(null).orElse(fallback);
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(readFailure);
        }
    }

    public WorkspaceArrangement.Shell shell(DisplaySetup setup, WorkspaceArrangement.Shell alternate) {
        return shells.getOrDefault(setup, alternate == null ? fallback : alternate);
    }

    boolean hasExactShell(DisplaySetup setup) { return shells.containsKey(setup); }

    public WorkspaceArrangement.Shell fallback() {
        return fallback;
    }

    public void save(DisplaySetup setup, WorkspaceArrangement.Shell shell) {
        if (shell.equals(shells.put(setup, shell))) return;
        fallback = shell;
        writes = writes.thenRunAsync(() -> {
            try {
                layouts.save(setup, shell);
            } catch (IOException ignored) {
                writeFailure.run();
            }
        });
    }

    public CompletableFuture<Void> writes() {
        return writes;
    }
}
