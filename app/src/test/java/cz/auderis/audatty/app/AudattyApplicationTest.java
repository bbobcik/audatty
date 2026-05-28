package cz.auderis.audatty.app;

import com.google.inject.Injector;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AudattyApplicationTest {

    @Test
    void shouldCreatePhaseZeroInjector() {
        // Given / When
        Injector injector = AudattyApplication.createInjector();

        // Then
        assertThat(injector.getInstance(AudattyLauncher.class)).isNotNull();
    }

    @Test
    void shouldParseHelpWithoutLaunchingUi() {
        // Given / When
        int exitCode = AudattyApplication.execute("--help");

        // Then
        assertThat(exitCode).isZero();
    }

    @Test
    void shouldRejectUnknownCommandLineOption() {
        // Given / When
        int exitCode = AudattyApplication.execute("--unknown-option");

        // Then
        assertThat(exitCode).isNotZero();
    }
}
