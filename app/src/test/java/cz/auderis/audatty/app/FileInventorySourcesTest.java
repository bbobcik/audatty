package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.app.gui.connection.FileInventorySources;
import cz.auderis.audatty.settings.inventory.FileInventoryException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class FileInventorySourcesTest {
    private static final String SOURCE = "managed";
    private static final Instant LOAD_TIME = Instant.parse("2026-01-02T03:04:05Z");
    private final ArrayDeque<Runnable> workers = new ArrayDeque<>();
    private final ArrayDeque<Runnable> callbacks = new ArrayDeque<>();

    @TempDir
    Path directory;

    @Test
    void failedRefreshRetainsLastSuccessForBrowsingAndRestart() throws IOException {
        Path inventory = writeInventory("one");
        var sources = createSources();
        var events = new ArrayList<FileInventorySources.View>();
        var starting = sources.refresh(SOURCE, inventory, events::add);
        assertThat(starting.state()).isEqualTo(FileInventorySources.State.REFRESHING);
        runRequest();
        var fresh = events.getLast();
        assertThat(fresh.state()).isEqualTo(FileInventorySources.State.FRESH);
        assertThat(fresh.snapshot().orElseThrow().loadedAt()).isEqualTo(LOAD_TIME);
        assertThat(sources.admits(SOURCE, inventory, fresh.generation())).isTrue();

        Files.delete(inventory);
        var refreshing = sources.refresh(SOURCE, inventory, events::add);
        assertThat(refreshing.snapshot()).isEqualTo(fresh.snapshot());
        assertThat(sources.admits(SOURCE, inventory, fresh.generation())).isFalse();
        runRequest();
        var stale = events.getLast();
        assertThat(stale.state()).isEqualTo(FileInventorySources.State.STALE);
        assertThat(stale.sourceFailure().orElseThrow().reason()).isEqualTo(FileInventoryException.Reason.SOURCE_UNREADABLE);
        assertThat(stale.snapshot()).isEqualTo(fresh.snapshot());
        assertThat(sources.admits(SOURCE, inventory, stale.generation())).isFalse();

        var restarted = createSources();
        restarted.refresh(SOURCE, inventory, events::add);
        runRequest();
        assertThat(events.getLast().state()).isEqualTo(FileInventorySources.State.STALE);
        assertThat(events.getLast().snapshot()).isEqualTo(fresh.snapshot());

        restarted.refresh(SOURCE, directory.resolve("moved.json"), events::add);
        runRequest();
        assertThat(events.getLast().state()).isEqualTo(FileInventorySources.State.UNAVAILABLE);
        assertThat(events.getLast().snapshot()).isEmpty();
    }

    @Test
    void coalescesQueuedRequestsAndDeliversOnlyCurrentGeneration() throws IOException {
        var sources = createSources();
        var events = new ArrayList<FileInventorySources.View>();
        Path inventory = writeInventory("one");
        sources.refresh(SOURCE, directory.resolve("other.json"), events::add);
        var first = sources.refresh(SOURCE, inventory, events::add);
        assertThat(workers).hasSize(1);
        workers.removeFirst().run();

        var second = sources.refresh(SOURCE, inventory, events::add);
        callbacks.removeFirst().run();
        assertThat(events).isEmpty();
        assertThat(sources.admits(SOURCE, inventory, first.generation())).isFalse();
        runRequest();
        assertThat(events).singleElement().satisfies(view -> assertThat(view.generation()).isEqualTo(second.generation()));

        sources.deactivate();
        assertThat(sources.admits(SOURCE, inventory, second.generation())).isFalse();
        assertThat(sources.current(SOURCE, inventory).snapshot()).isEmpty();
    }

    @Test
    void cacheWriteFailureKeepsFreshSnapshotEligible() throws IOException {
        Files.createFile(directory.resolve("cache"));
        var sources = createSources();
        Path inventory = writeInventory("one");
        var events = new ArrayList<FileInventorySources.View>();
        sources.refresh(SOURCE, inventory, events::add);
        runRequest();

        var view = events.getLast();
        assertThat(view.state()).isEqualTo(FileInventorySources.State.FRESH);
        assertThat(view.sourceFailure()).isEmpty();
        assertThat(view.cacheFailure().orElseThrow().reason()).isEqualTo(FileInventoryException.Reason.CACHE_WRITE_FAILED);
        assertThat(sources.admits(SOURCE, inventory, view.generation())).isTrue();
    }

    @Test
    void logsTheSameSafeReasonAsTheViewWithoutRawInventoryData() throws IOException {
        var logger = (Logger) LoggerFactory.getLogger(FileInventorySources.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try {
            String raw = "sensitive-fixture-text";
            Path inventory = Files.writeString(directory.resolve("private-fixture.json"), raw);
            var events = new ArrayList<FileInventorySources.View>();
            createSources().refresh(SOURCE, inventory, events::add);
            runRequest();

            var failure = events.getLast().sourceFailure().orElseThrow();
            assertThat(captured.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).contains(failure.reason().name(), failure.getMessage())
                        .doesNotContain(raw, inventory.toString());
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    private FileInventorySources createSources() {
        return new FileInventorySources(directory.resolve("cache"), Clock.fixed(LOAD_TIME, ZoneOffset.UTC),
                workers::addLast, callbacks::addLast);
    }

    private Path writeInventory(String id) throws IOException {
        return Files.writeString(directory.resolve("inventory.json"), """
                {"schemaVersion":1,"profiles":[{"id":"%s","name":"A","host":"example.test","port":22}]}
                """.formatted(id));
    }

    private void runRequest() {
        workers.removeFirst().run();
        callbacks.removeFirst().run();
    }
}
