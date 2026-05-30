package cz.auderis.audatty.app;

import com.google.inject.Injector;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides audatty application test behavior for desktop application code.
 */

class AudattyApplicationTest {

    /**
     * Coordinates the should create phase zero injector helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCreatePhaseZeroInjector() {
        // Given / When
        Injector injector = AudattyApplication.createInjector();

        // Then
        assertThat(injector.getInstance(AudattyLauncher.class)).isNotNull();
    }

    /**
     * Coordinates the should parse help without launching ui helper behavior for the surrounding workflow.
     */
    @Test
    void shouldParseHelpWithoutLaunchingUi() {
        // Given / When
        int exitCode = AudattyApplication.execute("--help");

        // Then
        assertThat(exitCode).isZero();
    }

    /**
     * Coordinates the should reject unknown command line option helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectUnknownCommandLineOption() {
        // Given / When
        int exitCode = AudattyApplication.execute("--unknown-option");

        // Then
        assertThat(exitCode).isNotZero();
    }
}
