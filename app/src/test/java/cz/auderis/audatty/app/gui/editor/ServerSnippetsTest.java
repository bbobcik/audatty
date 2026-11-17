package cz.auderis.audatty.app.gui.editor;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class ServerSnippetsTest {
    @org.junit.jupiter.api.Test
    void activatesTheAccountOwnedHelperAndPreservesExplicitSudoAuthenticationOptions() {
        var activation = new cz.auderis.audatty.ssh.SshSudoCompanion.Activation(
                java.util.UUID.fromString("ab304cac-28cb-4013-93ac-66498218076c"));
        assertThat(ServerSnippets.desktopSudoActivation(activation)).contains(
                "\"$HOME\"/'.audatty-sudo/ab304cac-28cb-4013-93ac-66498218076c/askpass'",
                " -O ", "A|n|S) exec sudo", "case \"${flags%\"$rest\"}\" in");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"default, 900", "reviewed_hold, 60"})
    void pinsTheHoldFunctionAndDurationInTheReviewedSnippet(String action, int seconds) throws Exception {
        var policy = new cz.auderis.audatty.settings.ShellTimeoutSettings(null, 0, 120, null, seconds, action, false, false);
        var snippet = ServerSnippets.render(ServerSnippets.Task.SHELL_TIMEOUT, ServerSnippets.Shell.BASH, null, policy);
        assertThat(snippet).contains("__audatty_timeout_action='" + action + "'", "__audatty_timeout_duration=" + seconds)
                .doesNotContain("@@", "\r");
    }

    @ParameterizedTest
    @EnumSource(ServerSnippets.Shell.class)
    void createsACompleteVariantForEachTask(ServerSnippets.Shell shell) throws Exception {
        var publicKey = ServerSnippets.render(ServerSnippets.Task.PUBLIC_KEY, shell, "ssh-ed25519 AAAAFixture");
        assertThat(publicKey).contains("ssh-ed25519 AAAAFixture", "authorized_keys").doesNotContain("@@PUBLIC_KEY@@");
        assertThat(ServerSnippets.render(ServerSnippets.Task.ANSI_PROMPT, shell, null)).isNotBlank();
        var sudo = ServerSnippets.render(ServerSnippets.Task.SUDO_ASKPASS, shell, null);
        assertThat(sudo).contains("SUDO_ASKPASS", "command sudo -A").doesNotContain("@@SUDO_BODY@@", "audatty_sudo COMMAND");
        assertThat(sudo).contains(shell == ServerSnippets.Shell.FISH ? "function sudo" : "alias sudo=");
    }

    @ParameterizedTest
    @EnumSource(ServerSnippets.Shell.class)
    void rendersReviewedShellIntegrationWithoutAnUnexpandedTemplate(ServerSnippets.Shell shell) throws Exception {
        var snippet = ServerSnippets.render(ServerSnippets.Task.SHELL_INTEGRATION, shell, null);

        assertThat(snippet).contains("7;file://", "133;A", "133;B", "133;C", "133;D;")
                .doesNotContain("@@", "authorized_keys");
    }
}
