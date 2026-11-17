package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SudoApprovalAcceptanceTest {
    @TempDir Path home;

    @Test
    void requiresAVerifiedSessionBeforeDesktopSudoCanBeEnabled() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("The test opens no SSH connection");
        })) {
            assertThat(edt(() -> menuItem(app.frame, "Set Up Desktop Sudo…").isEnabled())).isFalse();
            assertThat(edt(() -> menuItem(app.frame, "Review Sudo Request…").isEnabled())).isFalse();
        }
    }
}
