package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpFileOperation;
import cz.auderis.audatty.ssh.SftpEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFileActionsTest {
    @Test
    void shouldEvaluateCapturedEndpointGuardOnEdt() throws Exception {
        var captured = new AtomicReference<BooleanSupplier>();
        try (var worker = Executors.newVirtualThreadPerTaskExecutor()) {
            SwingUtilities.invokeAndWait(() -> {
                var browser = new SftpBrowser(() -> null, "Fixture", new SftpEndpoint.Local(),
                        SwingUtilities::isEventDispatchThread, Optional::empty, ".", new SftpCopyQueueTest.Transfers(),
                        worker, () -> false, () -> {}, LoggerFactory.getLogger(SftpFileActionsTest.class));
                captured.set(browser.operationGuard());
            });
            assertThat(worker.submit(() -> captured.get().getAsBoolean()).get()).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"false,0,CREATE_DIRECTORY,false", "true,0,CREATE_DIRECTORY,true", "true,1,RENAME,true",
            "true,2,RENAME,false", "true,2,MOVE,true", "true,0,DELETE,false"})
    void shouldApplyReviewedActionsThroughRemotePane(boolean remote, int count, SftpFileOperation.Kind kind, boolean expected) {
        assertThat(SftpFileActions.available(remote, count, kind)).isEqualTo(expected);
    }
}
