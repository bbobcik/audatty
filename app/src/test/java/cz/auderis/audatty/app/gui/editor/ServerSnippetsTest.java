package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServerSnippetsTest {
    @TempDir Path profile;

    @ParameterizedTest
    @CsvSource(delimiter = ';', textBlock = """
            # snippet;        manager; command
            service-status;   systemd; systemctl status --no-pager 'web server'
            service-status;   openrc;  rc-service 'web server' status
            service-status;   upstart; service 'web server' status
            service-restart;  systemd; systemctl restart 'web server'
            service-restart;  openrc;  rc-service 'web server' restart
            service-restart;  sysvinit; service 'web server' restart
            """)
    void branchesAServiceSnippetOnTheServiceManager(String id, String manager, String command) throws Exception {
        var body = renderService(id, Map.of("platform_service_manager", manager, "service_name", "web server"));

        assertThat(body).contains("case '" + manager + "' in").contains("$as_root " + command + " ;;");
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            service-status,  service_name,             platform_service_manager
            service-status,  platform_service_manager, service_name
            service-restart, service_name,             platform_service_manager
            service-restart, platform_service_manager, service_name
            """)
    void stopsAServiceSnippetWhenAVariableIsMissing(String id, String missing, String present) {
        assertThatThrownBy(() -> renderService(id, Map.of(present, "systemd")))
                .isInstanceOfSatisfying(SnippetFailure.class,
                        failure -> assertThat(failure.reason()).isEqualTo("REQUIRED_SNIPPET_VARIABLE"))
                .hasMessageContaining(missing);
    }

    private String renderService(String id, Map<String, String> variables) throws Exception {
        var library = new SnippetLibrary(profile);
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), dotenv -> variables);
        return ServerSnippets.renderFile(library, library.load(new SnippetLibrary.Key(SnippetShell.GENERIC, id)), null, context);
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "variables"})
    void preparesGenericScriptsForReview(String type) throws Exception {
        var source = Files.createDirectories(profile.resolve("snippets/generic")).resolve("check.sh");
        Files.writeString(source, """
                #~# audatty-snippet: check
                #~# name: Check interpreter
                #~# description: Check generic scripts.
                #~# template-type: %s
                echo @@{audatty_shell}@@
                """.formatted(type));
        var library = new SnippetLibrary(profile);
        var shell = SnippetShell.valueOf("GENERIC");
        var entry = library.list(shell).stream().filter(candidate -> candidate.key().id().equals("check"))
                .findFirst().orElseThrow();
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), dotenv -> dotenv);
        var template = library.load(entry.key());
        var draft = ServerSnippets.render(library, template, null, context);
        assertThat(draft).startsWith("command sh -c ").doesNotContain("#~#")
                .contains(type.equals("none") ? "@@{audatty_shell}@@" : "generic");
        assertThat(ServerSnippets.renderFile(library, template, null, context))
                .isEqualTo(type.equals("none") ? "echo @@{audatty_shell}@@\n" : "echo 'generic'\n");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void stripsTheHeaderAndReportsTheOriginalFileLine(boolean variables) throws Exception {
        var source = Files.createDirectories(profile.resolve("snippets/bash")).resolve("check.sh");
        Files.writeString(source, """
                #!/usr/bin/env bash
                #~# audatty-snippet: check
                #~# name: Test diagnostic line
                #~# description: Test a required variable.
                #~# template-type: %s
                printf '%%s' @@{missing:?}@@
                """.formatted(variables ? "variables" : "none"));
        var library = new SnippetLibrary(profile);
        var template = library.load(new SnippetLibrary.Key(SnippetShell.BASH, "check"));
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), dotenv -> dotenv);
        if (variables) {
            assertThatThrownBy(() -> ServerSnippets.render(library, template, null, context))
                    .isInstanceOf(SnippetFailure.class).hasMessageContaining("check.sh:6", "missing");
        } else {
            assertThat(ServerSnippets.render(library, template, null, context))
                    .isEqualTo("#!/usr/bin/env bash\nprintf '%s' @@{missing:?}@@\n");
        }
    }
    @org.junit.jupiter.api.Test
    void activatesTheAccountOwnedHelperAndPreservesExplicitSudoAuthenticationOptions() {
        var activation = new cz.auderis.audatty.ssh.SshSudoCompanion.Activation(
                java.util.UUID.fromString("ab304cac-28cb-4013-93ac-66498218076c"));
        assertThat(ServerSnippets.desktopSudoActivation(activation)).contains(
                "\"$HOME\"/'.audatty-sudo/ab304cac-28cb-4013-93ac-66498218076c/askpass'",
                " -O ", "A|n|S) exec sudo", "case \"${flags%\"$rest\"}\" in");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"default, 900", "reviewed_hold, 999999999"})
    void keepsTheSameSetupSnippetForDifferentHoldSettings(String action, long seconds) throws Exception {
        var policy = new cz.auderis.audatty.settings.ShellTimeoutSettings(null, 0, 120, null, seconds, action, false, false);
        var snippet = ServerSnippets.render(ServerSnippets.Task.SHELL_TIMEOUT, ServerSnippets.Shell.BASH, null, policy);
        assertThat(snippet).isEqualTo(ServerSnippets.render(ServerSnippets.Task.SHELL_TIMEOUT, ServerSnippets.Shell.BASH, null))
                .contains("audatty-timeout;2").doesNotContain("@@", "\r");
    }

    @org.junit.jupiter.api.Test
    void rendersTheCopiedFishPublicKeyWithItsSupportFile() throws Exception {
        var library = new SnippetLibrary(profile);
        var key = new SnippetLibrary.Key(SnippetShell.FISH, "public-key");
        assertThat(library.exportBuiltIns().failures()).isEmpty();
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), dotenv -> dotenv);
        var script = ServerSnippets.render(library, library.load(key), "ssh-ed25519 AAAAFixture apostrophe's", context);
        assertThat(script).startsWith("command sh -c '(").contains("authorized_keys", "AAAAFixture")
                .doesNotContain("#~#", "@@PUBLIC_KEY@@", "@@INSTALLER@@");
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
