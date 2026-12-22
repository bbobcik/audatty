package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.app.gui.shell.WindowPlacementSupport;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.WindowPlacement;

import javax.swing.SwingUtilities;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** Local window preferences with independent placement for each tool and display setup. */
public final class DialogPlacementPreferences {
    public enum Type { SFTP, TERMINAL_CAPTURE, HELP }
    record Key(Type type, DisplaySetup setup) {
        Key { Objects.requireNonNull(type); Objects.requireNonNull(setup); }
    }
    record Entry(Key key, WindowPlacement placement) {
        Entry {
            Objects.requireNonNull(key);
            if (placement == null || !placement.hasUsableSize()) throw new IllegalArgumentException("Invalid dialog bounds");
        }
    }
    record Document(int version, List<Entry> entries) {
        Document {
            entries = List.copyOf(entries);
            if (version != 1 || entries.stream().map(Entry::key).distinct().count() != entries.size()) {
                throw new IllegalArgumentException("Invalid dialog placement document");
            }
        }
    }

    private static final class Managed {
        final Type type;
        final Dimension preferred;
        final WindowPlacementSupport placement;
        Rectangle previousBounds;
        Rectangle pendingBounds;
        long movement;

        Managed(Window dialog, Type type) {
            this.type = type;
            preferred = dialog.getSize();
            placement = new WindowPlacementSupport(dialog);
        }
    }

    private final WorkspaceMetadataFile<Document> file;
    private final Consumer<String> failure;
    private final HashMap<Key, WindowPlacement> saved = new HashMap<>();
    private final HashMap<Key, Long> lastSavedMovement = new HashMap<>();
    private final IdentityHashMap<Window, Managed> open = new IdentityHashMap<>();
    private CompletableFuture<Void> writes = CompletableFuture.completedFuture(null);
    private DisplaySetup setup;
    private long nextMovement;

    public DialogPlacementPreferences(Path home, SettingsJsonMapper mapper, Consumer<String> failure) {
        file = new WorkspaceMetadataFile<>(home.resolve("dialog-placement-v1.json"), mapper, Document.class);
        this.failure = failure;
    }

    public void load() throws IOException {
        for (var entry : read().entries()) saved.put(entry.key(), entry.placement());
    }

    private Document read() throws IOException {
        return file.read().orElseGet(() -> new Document(1, List.of()));
    }

    public void show(Window dialog, Type type) {
        if (setup == null) setup = DisplaySetup.current().orElse(null);
        var managed = new Managed(dialog, type);
        open.put(dialog, managed);
        place(dialog, managed);
        dialog.addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent event) { moved(); }
            @Override public void componentResized(ComponentEvent event) { moved(); }

            private void moved() {
                if (!dialog.getBounds().equals(managed.previousBounds)) managed.movement = ++nextMovement;
            }
        });
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                if (setup != null && DisplaySetup.current().filter(setup::equals).isPresent()) capture(dialog, managed, true);
                open.remove(dialog);
            }
        });
    }

    public void changeSetup(DisplaySetup current) {
        if (current.equals(setup)) return;
        setup = current;
        open.forEach(this::place);
    }

    public boolean manages(Window window) { return open.containsKey(window); }

    public void recoverStableSetup() {
        open.forEach((dialog, managed) -> {
            if (!dialog.isShowing()) return;
            dialog.setBounds(managed.previousBounds);
            WindowPlacementSupport.recover(dialog);
            managed.pendingBounds = null;
        });
    }

    private void place(Window dialog, Managed managed) {
        var placement = setup == null ? null : saved.get(new Key(managed.type, setup));
        if (placement == null) {
            dialog.setSize(managed.preferred);
            dialog.setLocationRelativeTo(dialog.getOwner());
            WindowPlacementSupport.recover(dialog);
        } else {
            managed.placement.restore(placement, managed.preferred);
        }
        managed.previousBounds = dialog.getBounds();
        managed.pendingBounds = null;
    }

    public void captureStable(DisplaySetup current, boolean immediate) {
        if (!current.equals(setup)) changeSetup(current);
        open.entrySet().stream().filter(entry -> entry.getKey().isShowing())
                .sorted(java.util.Comparator.comparingLong(entry -> entry.getValue().movement))
                .forEach(entry -> capture(entry.getKey(), entry.getValue(), immediate));
    }

    private void capture(Window dialog, Managed managed, boolean immediate) {
        // Only the normal bounds of a maximized or minimized window are worth restoring.
        if (dialog instanceof Frame frame && frame.getExtendedState() != Frame.NORMAL) return;
        var bounds = dialog.getBounds();
        if ((immediate || bounds.equals(managed.pendingBounds)) && !bounds.equals(managed.previousBounds)) {
            managed.previousBounds = bounds;
            var key = new Key(managed.type, setup);
            var placement = WindowPlacementSupport.placementOf(bounds, false);
            if (managed.movement == 0) managed.movement = ++nextMovement;
            if (placement.hasUsableSize() && managed.movement >= lastSavedMovement.getOrDefault(key, 0L)) {
                lastSavedMovement.put(key, managed.movement);
                if (!placement.equals(saved.put(key, placement))) {
                    writes = writes.thenRunAsync(() -> save(new Entry(key, placement)));
                }
            }
        }
        managed.pendingBounds = bounds;
    }

    private void save(Entry entry) {
        try {
            file.locked(() -> {
                var entries = new ArrayList<>(read().entries());
                entries.removeIf(prior -> prior.key().equals(entry.key()));
                entries.add(entry);
                file.write(new Document(1, entries));
            });
        } catch (IOException ignored) {
            SwingUtilities.invokeLater(() -> failure.accept("Dialog positions could not be saved. Check the Audatty directory permissions and move the dialog to retry."));
        }
    }

    public CompletableFuture<Void> writes() {
        return writes;
    }
}
