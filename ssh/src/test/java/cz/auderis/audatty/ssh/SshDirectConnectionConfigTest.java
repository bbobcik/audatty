package cz.auderis.audatty.ssh;

import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.ConfigFileHostEntryResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshDirectConnectionConfigTest {
    @TempDir
    Path directory;

    @Test
    void retainsExplicitAccountAndPortWhenMinaKeepsThem() throws IOException {
        Path config = Files.writeString(directory.resolve("config"), """
                Host 127.0.0.1
                    Port 3023
                    User ambient-user
                """);
        var client = new SshClient();
        client.setHostConfigEntryResolver(new ConfigFileHostEntryResolver(config));
        var parameters = new SshConnectionParameters("127.0.0.1", 3022, "explicit-user", new SshAuthentication.Password(new char[0]));

        var entry = SshDirectConnectionConfig.resolve(client, parameters);
        assertThat(entry.getHostName()).isEqualTo(parameters.host());
        assertThat(entry.getPort()).isEqualTo(parameters.port());
        assertThat(entry.getUsername()).isEqualTo(parameters.username());
    }

    @ParameterizedTest
    @ValueSource(strings = {"HostName localhost", "ProxyJump fixture-hop", "ProxyCommand fixture-command"})
    void rejectsAnImplicitOverrideBeforeStartingTransport(String directive) throws IOException {
        Path config = Files.writeString(directory.resolve("config"), "Host 127.0.0.1\n    " + directive + "\n");
        var resolver = new ConfigFileHostEntryResolver(config);
        String host = "127.0.0.1";
        int port = 3022;
        String account = "fixture-user";
        // The same file-backed resolution that MINA's default client uses matches this request.
        assertThat(resolver.resolveEffectiveHost(host, port, null, account, null, null)).isNotNull();
        var started = new AtomicBoolean();
        var connector = new ApacheMinaSshShellSessionConnector(() -> {
            var client = new SshClient() {
                @Override
                public void start() {
                    started.set(true);
                    throw new AssertionError("Fixture must not start a transport");
                }
            };
            client.setHostConfigEntryResolver(resolver);
            return client;
        }, null, SshTerminalIdentity.conservativeDefault());
        var parameters = new SshConnectionParameters(host, port, account, new SshAuthentication.Password(new char[0]));

        assertThatThrownBy(() -> connector.connect(parameters, new TerminalSize(80, 24), _ -> {}))
                .isInstanceOf(IOException.class).hasMessageContaining("OpenSSH");
        assertThat(started).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void usesOnlyTheSelectedAuthenticationWithMatchingOpenSshIdentityRules(boolean useKey) throws IOException {
        Path config = Files.writeString(directory.resolve("config"), """
                Host 127.0.0.1
                    IdentityFile selected-key
                    CertificateFile unrelated-certificate
                    IdentityAgent unrelated-agent
                Host *
                    IdentityFile additional-key
                """);
        var client = new SshClient();
        var resolver = new ConfigFileHostEntryResolver(config);
        client.setHostConfigEntryResolver(resolver);
        var auth = useKey ? new SshAuthentication.PublicKeyFile(Path.of("selected-key"))
                : new SshAuthentication.Password(new char[0]);
        var parameters = new SshConnectionParameters("127.0.0.1", 3022, "fixture-user", auth);
        assertThat(resolver.resolveEffectiveHost(parameters.host(), parameters.port(), null, parameters.username(), null, null)
                .getIdentities()).hasSize(2);

        var entry = SshDirectConnectionConfig.resolve(client, parameters);

        assertThat(entry.getHostName()).isEqualTo(parameters.host());
        assertThat(entry.getPort()).isEqualTo(parameters.port());
        assertThat(entry.getUsername()).isEqualTo(parameters.username());
        assertThat(entry.getIdentities()).isEmpty();
        assertThat(entry.getProperty("CertificateFile")).isNull();
        assertThat(entry.getProperty("IdentityAgent")).isNull();
    }
}
