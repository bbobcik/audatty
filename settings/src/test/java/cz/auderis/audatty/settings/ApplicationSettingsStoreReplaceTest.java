package cz.auderis.audatty.settings;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

class ApplicationSettingsStoreReplaceTest {

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @CsvSource({"0,true,1", "1,true,2", "3,true,4", "6,true,7", "100,false,7"})
    void retriesWhileTheSettingsFileIsBusy(int busyAttempts, boolean saved, int expectedAttempts) throws Exception {
        var file = tempDir.resolve("settings.json");
        new ApplicationSettingsStore(file, new SettingsJsonMapper()).save(ApplicationSettings.defaults());
        var previous = Files.readString(file);
        var attempts = new AtomicInteger();
        var store = new ApplicationSettingsStore(file, new SettingsJsonMapper(), (source, target) -> {
            if (attempts.incrementAndGet() <= busyAttempts) {
                throw new AccessDeniedException(target.toString());
            }
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        });
        var changed = new ApplicationSettings("Audatty", "", 2222, "", "", 1000,
                ApplicationSettings.defaults().terminalPreferences());
        var log = (Logger) LoggerFactory.getLogger(ApplicationSettingsStore.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        log.addAppender(events);
        try {
            if (saved) {
                store.save(changed);
                assertThat(store.load().lastPort()).isEqualTo(2222);
            } else {
                assertThatIOException().isThrownBy(() -> store.save(changed))
                        .withMessage("Cannot replace settings. The previous settings remain in place.");
                assertThat(Files.readString(file)).isEqualTo(previous);
                assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage).anySatisfy(message ->
                        assertThat(message).contains("SETTINGS_WRITE_FAILED", "AccessDeniedException")
                                .doesNotContain(tempDir.toString()));
            }
        } finally {
            log.detachAppender(events);
        }
        assertThat(attempts).hasValue(expectedAttempts);
        try (var files = Files.list(tempDir)) {
            assertThat(files).containsExactly(file);
        }
    }
}
