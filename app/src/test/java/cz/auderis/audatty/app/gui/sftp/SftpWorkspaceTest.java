package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.ssh.*;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SftpWorkspaceTest {
    @Test
    void shouldKeepQueueAndRequestAcrossHosts() throws Exception {
        var fixture = new Fixture();
        SwingUtilities.invokeAndWait(() -> {
            var workspace = fixture.workspace();
            var firstHost = new JPanel();
            var secondHost = new JPanel();
            firstHost.add(workspace.component());
            var queue = workspace.queue();
            queue.enqueue(fixture.plan, Map.of(), () -> true);

            secondHost.add(workspace.component());

            assertThat(workspace.component().getParent()).isSameAs(secondHost);
            assertThat(workspace.queue()).isSameAs(queue);
            assertThat(fixture.service.started).containsExactly(fixture.plan);
            workspace.closeAsync();
            fixture.service.active.complete(new SftpCopyJob.Result(List.of()));
        });
    }

    @Test
    void shouldCloseOnceAndWaitForQueueCleanup() throws Exception {
        var fixture = new Fixture();
        var completion = new AtomicReference<CompletableFuture<Void>>();
        SwingUtilities.invokeAndWait(() -> {
            var workspace = fixture.workspace();
            workspace.queue().enqueue(fixture.plan, Map.of(), () -> true);

            completion.set(workspace.closeAsync().toCompletableFuture());

            assertThat(workspace.closeAsync()).isSameAs(completion.get());
            assertThat(completion.get()).isNotDone();
            assertThat(fixture.service.cancelled).isTrue();
            fixture.service.active.complete(new SftpCopyJob.Result(List.of()));
        });
        SwingUtilities.invokeAndWait(() -> assertThat(completion.get()).isCompleted());
    }

    private static final class Fixture {
        private final SftpCopyQueueTest.Transfers service = new SftpCopyQueueTest.Transfers();
        private final SftpCopyPlan plan = new SftpCopyPlan(new SftpLocation(new SftpEndpoint.Local(), "/source"),
                new SftpLocation(new SftpEndpoint.Local(), "/destination"), List.of(), SftpCopyPlan.AccessPolicy.VOLUME, null, null);

        private SftpWorkspace workspace() {
            var parameters = new SshConnectionParameters("fixture.example.test", 22, "fixture",
                    new SshAuthentication.Password(new char[0]));
            var appearance = SftpAppearances.profile(null, null, ExecutionContext.Environment.UNSPECIFIED);
            return new SftpWorkspace(SftpWorkspace.Opening.profile(null, parameters, "Fixture", appearance, appearance, ignored -> {}), service);
        }
    }
}
