package cz.auderis.audatty.app;

import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class AudattyLauncherTest {

    @Test
    void shouldCreatePlaceholderWindowOnEventDispatchThreadWhenGraphicsAreAvailable() {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Window construction requires a graphical environment");

        // Given
        AudattyLauncher launcher = AudattyApplication.createInjector().getInstance(AudattyLauncher.class);
        AtomicReference<String> title = new AtomicReference<>();

        // When
        SwingTestSupport.runOnEdtAndWait(() -> {
            var frame = launcher.createMainWindow();
            try {
                title.set(frame.getTitle());
            } finally {
                frame.dispose();
            }
        });

        // Then
        assertThat(title).hasValue("Audatty");
    }
}
