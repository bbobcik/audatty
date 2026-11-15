package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class ServerSnippetsTest {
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
