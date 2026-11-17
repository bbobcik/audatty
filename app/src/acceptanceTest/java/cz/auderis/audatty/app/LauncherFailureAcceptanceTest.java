package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.mcp.SwingMcpApprovalHandler;

import com.google.inject.Guice;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LauncherFailureAcceptanceTest {
    @TempDir Path profile;

    @Test
    void edtStartupFailureStopsRuntimeAndCompletesLifetimeExceptionally() throws Exception {
        var injector = Guice.createInjector(new AudattyModule(profile));
        var stopped = new AtomicBoolean();
        McpRuntime runtime = new McpRuntime() {
            public void start() { }
            public void stop() { stopped.set(true); }
            public McpRuntimeStatus status() { return null; }
        };
        var launcher = new AudattyLauncher(injector.getInstance(LookAndFeelInstaller.class),
                injector.getInstance(MainWindowFactory.class), runtime, injector.getInstance(SwingMcpApprovalHandler.class));
        var lifetime = new AtomicReference<CompletableFuture<Void>>();
        SwingTestSupport.runOnEdtAndWait(() -> lifetime.set(launcher.launch()));
        assertThatThrownBy(() -> lifetime.get().get(15, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(NullPointerException.class);
        assertThat(stopped).isTrue();
    }
}
