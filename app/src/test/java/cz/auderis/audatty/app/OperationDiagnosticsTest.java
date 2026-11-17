package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.concurrent.ExecutionException;

import static org.assertj.core.api.Assertions.assertThat;

class OperationDiagnosticsTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void logsTheSameRecoveryTextWithoutFileOrExceptionPayloads(boolean collision) {
        var context = new LoggerContext();
        try {
            Logger logger = context.getLogger("fixture.operation");
            var captured = new ListAppender<ILoggingEvent>();
            captured.setContext(context);
            captured.start();
            logger.addAppender(captured);
            var failure = collision ? new FileAlreadyExistsException("private-fixture-file") : new IOException("private-fixture-file");
            String guidance = OperationDiagnostics.forFailure(logger, "Save terminal capture", new ExecutionException(failure),
                    "Choose a writable directory and try again.");

            assertThat(captured.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).contains("Save terminal capture", failure.getClass().getSimpleName(), guidance)
                        .doesNotContain("private-fixture-file");
                assertThat(event.getThrowableProxy()).isNull();
            });
            assertThat(guidance).contains(collision ? "Choose a new file name" : "Choose a writable directory");
        } finally {
            context.stop();
        }
    }
}
