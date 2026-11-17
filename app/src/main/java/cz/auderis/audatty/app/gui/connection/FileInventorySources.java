package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.inventory.FileInventoryCache;
import cz.auderis.audatty.settings.inventory.FileInventoryException;
import cz.auderis.audatty.settings.inventory.FileInventoryReader;
import cz.auderis.audatty.settings.inventory.FileInventorySnapshot;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Coalesces local inventory refreshes and exposes the generation used for connection admission. */
@Slf4j
public final class FileInventorySources {
    public enum State { REFRESHING, FRESH, STALE, UNAVAILABLE }

    public record View(State state, long generation, Optional<FileInventorySnapshot> snapshot,
                Optional<FileInventoryException> sourceFailure, Optional<FileInventoryException> cacheFailure) {
        private static View unavailable(long generation) {
            return new View(State.UNAVAILABLE, generation, Optional.empty(), Optional.empty(), Optional.empty());
        }

        public Optional<String> metadataWarning() {
            if (snapshot.isEmpty()) {
                return Optional.empty();
            }
            var profiles = snapshot.orElseThrow().profiles();
            int affected = 0;
            int firstRow = 0;
            for (int index = 0; index < profiles.size(); index++) {
                if (!profiles.get(index).invalidFacets().isEmpty()) {
                    if (affected == 0) {
                        firstRow = index + 1;
                    }
                    affected++;
                }
            }
            if (affected == 0) {
                return Optional.empty();
            }
            return Optional.of("File inventory metadata is invalid in " + affected + " profile(s), starting at row "
                    + firstRow + ". Correct the metadata in the inventory file, then select Refresh.");
        }
    }

    private record Declaration(String id, String location) {
        static Declaration of(String id, Path path) {
            return new Declaration(Objects.requireNonNull(id), path.toString());
        }
    }

    private record Refresh(Declaration declaration, Path path, View previous, long generation, Consumer<View> completed) {}

    private final FileInventoryReader reader = new FileInventoryReader();
    private final FileInventoryCache cache;
    private final Clock clock;
    private final Executor worker;
    private final Executor callbacks;

    private Declaration active;
    private View view = View.unavailable(0);
    private Refresh pending;
    private boolean working;

    public FileInventorySources(Path cacheDirectory) {
        this(cacheDirectory, Clock.systemUTC(), work -> Thread.ofVirtual().name("audatty-inventory-refresh").start(work),
                SwingUtilities::invokeLater);
    }

    public FileInventorySources(Path cacheDirectory, Clock clock, Executor worker, Executor callbacks) {
        cache = new FileInventoryCache(cacheDirectory);
        this.clock = clock;
        this.worker = worker;
        this.callbacks = callbacks;
    }

    public View refresh(String sourceId, Path location, Consumer<View> completed) {
        View refreshing;
        boolean start;
        synchronized (this) {
            var declaration = Declaration.of(sourceId, location);
            View previous = lookup(declaration);
            refreshing = new View(State.REFRESHING, view.generation() + 1, previous.snapshot(),
                    previous.sourceFailure(), previous.cacheFailure());
            active = declaration;
            view = refreshing;
            pending = new Refresh(declaration, location, previous, refreshing.generation(), completed);
            start = !working;
            working = true;
        }
        if (start) {
            worker.execute(this::drain);
        }
        return refreshing;
    }

    public synchronized View current(String sourceId, Path location) {
        return lookup(Declaration.of(sourceId, location));
    }

    public synchronized boolean admits(String sourceId, Path location, long generation) {
        View current = lookup(Declaration.of(sourceId, location));
        return current.state() == State.FRESH && current.generation() == generation;
    }

    public synchronized void deactivate() {
        active = null;
        pending = null;
        view = View.unavailable(view.generation() + 1);
    }

    private View lookup(Declaration declaration) {
        return declaration.equals(active) ? view : View.unavailable(view.generation());
    }

    private void drain() {
        while (true) {
            Refresh request;
            synchronized (this) {
                request = pending;
                if (request == null) {
                    working = false;
                    return;
                }
                pending = null;
            }
            View result = load(request);
            synchronized (this) {
                if (view.generation() != request.generation()) {
                    continue;
                }
                view = result;
            }
            report(result);
            callbacks.execute(() -> {
                if (current(request.declaration().id(), request.path()) == result) {
                    request.completed().accept(result);
                }
            });
        }
    }

    private View load(Refresh request) {
        FileInventorySnapshot snapshot;
        try {
            snapshot = reader.read(request.path(), clock.instant());
        } catch (FileInventoryException sourceFailure) {
            return recover(request, sourceFailure);
        }
        Optional<FileInventoryException> cacheFailure = Optional.empty();
        if (current(request.declaration().id(), request.path()).generation() == request.generation()) {
            try {
                cache.save(request.declaration().id(), request.path(), snapshot);
            } catch (FileInventoryException failure) {
                cacheFailure = Optional.of(failure);
            }
        }
        return new View(State.FRESH, request.generation(), Optional.of(snapshot), Optional.empty(), cacheFailure);
    }

    private View recover(Refresh request, FileInventoryException failure) {
        var cached = request.previous().snapshot();
        var cacheFailure = request.previous().cacheFailure();
        if (cached.isEmpty()) {
            try {
                cached = cache.load(request.declaration().id(), request.path());
                cacheFailure = Optional.empty();
            } catch (FileInventoryException cacheReadFailure) {
                cacheFailure = Optional.of(cacheReadFailure);
            }
        }
        State state = cached.isPresent() ? State.STALE : State.UNAVAILABLE;
        return new View(state, request.generation(), cached, Optional.of(failure), cacheFailure);
    }

    private static void report(View result) {
        result.sourceFailure().ifPresent(failure -> log.warn("File inventory refresh failed state={} reason={}. {}",
                result.state(), failure.reason(), failure.getMessage()));
        result.cacheFailure().ifPresent(failure -> log.warn("File inventory cache operation failed reason={}. {}",
                failure.reason(), failure.getMessage()));
        result.metadataWarning().ifPresent(message -> log.warn("{}", message));
    }
}
