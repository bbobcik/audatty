package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshSudoCompanion;
import cz.auderis.audatty.ssh.SudoCompanionFixture;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SudoApprovalAcceptanceTest {
    private enum Response { ONE_TIME_ENTRY, VAULT }
    @TempDir Path home;

    @Test
    void requiresAVerifiedSessionBeforeDesktopSudoCanBeEnabled() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("The test opens no SSH connection");
        })) {
            assertThat(edt(() -> menuItem(app.frame, "Session Settings…").isEnabled())).isFalse();
            for (String title : java.util.List.of("Set Up Desktop Sudo…", "Review Sudo Request…", "Stop Desktop Sudo")) {
                org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
                        .isThrownBy(() -> menuItem(app.frame, title));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Response.class)
    void cancellationAndRetirementInvalidateTheOriginalCompanionAcrossATabSwitch(Response response) throws Exception {
        seedVaultAndSameNamedProfiles();
        var companions = new AtomicReference<SudoCompanionFixture>();
        var writes = new CopyOnWriteArrayList<String>();
        var publicKey = KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            var host = parameters.host();
            var key = HostKeyIdentity.fromPublicKey(host, parameters.port(), publicKey);
            var binding = new SshConnectionBinding(UUID.randomUUID(), SshConnectionPurpose.SHELL,
                    host, parameters.port(), parameters.username(), InetSocketAddress.createUnresolved(host, parameters.port()),
                    HostKeyVerificationResult.accepted(key, HostKeyVerificationStatus.KNOWN_MATCH));
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public Optional<SshConnectionBinding> connectionBinding() { return Optional.of(binding); }
                @Override public void write(byte[] bytes) { writes.add(host + ":" + new String(bytes, StandardCharsets.UTF_8)); }
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
                @Override public SshSudoCompanion openSudoCompanion(SshSudoCompanion.Activation activation) throws IOException {
                    var fixture = new SudoCompanionFixture();
                    companions.set(fixture);
                    return fixture.companion();
                }
            };
        })) {
            app.useFixturePublicKey("gateway");
            app.useFixturePublicKey("staging");
            app.open("gateway");
            await(() -> menuItem(app.frame, "Session Settings…").isEnabled());
            await(() -> app.sessions().anyMatch(node -> node.coordinator().executionContext().binding().isPresent()));
            var original = edt(() -> app.sessions().findFirst().orElseThrow());
            var configuration = openConfiguration(app);
            edt(() -> settingsTabs(configuration).setSelectedIndex(1));
            var review = reviewActivation(app, configuration);
            var cancelled = companions.get();
            app.answer(review, "Cancel");
            await(() -> cancelled.closed() && enabledButton(configuration, "Set Up Desktop Sudo…"));
            assertThat(writes).isEmpty();

            review = reviewActivation(app, configuration);
            var active = companions.get();
            app.open("staging");
            await(() -> app.sessions().filter(node -> node.status().connectionState() == SshConnectionState.CONNECTED).count() == 2);
            app.answer(review, "Activate");
            await(() -> writes.stream().anyMatch(write -> write.contains("_audatty_desktop_sudo")));
            assertThat(writes).allMatch(write -> write.startsWith("gateway.example.test:"));
            app.answer(configuration, "Cancel");
            await(() -> !configuration.isShowing());

            active.request();
            edt(() -> app.factory.activateSession(original, true));
            await(() -> original.coordinator().desktopSudo().flatMap(value -> value.pendingRequest()).isPresent());
            var pendingConfiguration = openConfiguration(app);
            assertThat(edt(() -> settingsTabs(pendingConfiguration).getSelectedIndex())).isEqualTo(1);
            app.answer(pendingConfiguration, "Review Sudo Request…");
            var approval = app.dialog("Approve Desktop Sudo");
            assertThat(edt(() -> children(approval).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .anyMatch(area -> area.getLineWrap() && area.getText().contains("operator@gateway.example.test:22")))).isTrue();
            JDialog prompt;
            String submit;
            String input;
            if (response == Response.VAULT) {
                app.answer(approval, "Use Vault Entry");
                app.answer(app.dialog("Desktop Sudo Vault Entry"), "OK");
                prompt = app.dialog("Unlock Sensitive Text Vault");
                var originalBinding = edt(() -> original.coordinator().executionContext().binding().orElseThrow());
                edt(() -> app.factory.reconnectSession(original, () -> true));
                await(() -> original.coordinator().executionContext().binding().filter(binding -> !binding.equals(originalBinding))
                        .isPresent());
                submit = "Unlock Vault";
                input = "421764";
            } else {
                app.answer(approval, "Enter Password");
                prompt = app.dialog("Desktop Sudo Password");
                edt(() -> original.coordinator().disconnect());
                submit = "OK";
                input = "fixture-after-disconnect";
            }
            await(active::closed);
            edt(() -> children(prompt).filter(JPasswordField.class::isInstance).map(JPasswordField.class::cast)
                    .findFirst().orElseThrow().setText(input));
            app.answer(prompt, submit);
            await(() -> !prompt.isShowing());
            app.answer(pendingConfiguration, "Cancel");
            await(() -> !pendingConfiguration.isShowing());
            assertThat(active.responseBytes()).isZero();
            assertThat(writes).noneMatch(write -> write.contains("fixture-after-disconnect") || write.contains("fixture-vault-value"));
        }
    }

    private void seedVaultAndSameNamedProfiles() throws IOException {
        var profile = Files.createDirectories(home.resolve(".audatty"));
        Files.writeString(profile.resolve("settings.json"), """
                {"applicationName":"Audatty fixture","lastPort":22,
                 "sensitiveTextEntries":[{"id":"fixture","name":"Fixture password"}],
                 "configurationTree":{"version":2,"sources":[
                   {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                     "rootGroup":{"id":"root","name":"Connections","servers":[
                       {"id":"gateway","name":"Gateway","host":"gateway.example.test","port":22,
                         "username":"operator","authentication":"KEYBOARD_INTERACTIVE"},
                       {"id":"staging","name":"Gateway","host":"staging.example.test","port":22,
                         "username":"operator","authentication":"KEYBOARD_INTERACTIVE"}]}}]}}
                """);
        var vault = new SensitiveTextVault(profile.resolve("sensitive-text.vault"));
        char[] pin = "421764".toCharArray();
        char[] value = "fixture-vault-value".toCharArray();
        try {
            vault.open(pin, true);
            vault.save("fixture", value);
        } finally {
            Arrays.fill(pin, '\0');
            Arrays.fill(value, '\0');
            vault.lock();
        }
    }

    private static JDialog openConfiguration(GuiWorkspaceFixture app) throws InterruptedException {
        clickMenu(app, "Session Settings…");
        return app.dialog("Session Settings");
    }

    private static javax.swing.JTabbedPane settingsTabs(JDialog configuration) {
        return children(configuration).filter(javax.swing.JTabbedPane.class::isInstance)
                .map(javax.swing.JTabbedPane.class::cast).findFirst().orElseThrow();
    }

    private static boolean enabledButton(JDialog configuration, String text) {
        return buttons(configuration).anyMatch(button -> text.equals(button.getText()) && button.isEnabled());
    }

    private static JDialog reviewActivation(GuiWorkspaceFixture app, JDialog configuration) throws InterruptedException {
        app.answer(configuration, "Set Up Desktop Sudo…");
        app.answer(app.dialog("Set Up Desktop Sudo"), "Continue");
        var review = app.dialog("Review Desktop Sudo Activation");
        edt(() -> {
            assertThat(children(review).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .anyMatch(area -> !area.isEditable() && area.getText().contains("_audatty_desktop_sudo"))).isTrue();
            assertThat(children(review).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> label.getText().startsWith("Activate in Gateway")
                            && label.getText().endsWith("operator@gateway.example.test:22"))).isTrue();
            assertThat(buttons(review).noneMatch(button -> "Use Selected Session".equals(button.getText()))).isTrue();
        });
        return review;
    }

    private static void clickMenu(GuiWorkspaceFixture app, String title) {
        SwingUtilities.invokeLater(() -> menuItem(app.frame, title).doClick(0));
    }
}
