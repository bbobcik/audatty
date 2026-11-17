package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@Timeout(30)
class SshForwardingMetricsIT {
    private static final String LOOPBACK = "127.0.0.1";
    private static final int REMOTE_TARGET = 18888;
    @Container
    private static final GenericContainer<?> SERVER = new GenericContainer<>(new ImageFromDockerfile()
            .withFileFromClasspath("authorized_keys", "ssh/authorized_keys")
            .withDockerfileFromBuilder(builder -> builder.from("alpine:3.20")
                    .run("apk add --no-cache openssh-server bash python3")
                    .run("adduser -D -s /bin/bash fixture && passwd -d fixture && ssh-keygen -A"
                            + " && mkdir -p /run/sshd /home/fixture/.ssh")
                    .copy("authorized_keys", "/home/fixture/.ssh/authorized_keys")
                    .run("chown -R fixture:fixture /home/fixture/.ssh && chmod 700 /home/fixture/.ssh"
                            + " && chmod 600 /home/fixture/.ssh/authorized_keys")
                    .cmd("/usr/sbin/sshd", "-D", "-e", "-o", "PubkeyAcceptedAlgorithms=+ssh-rsa",
                            "-o", "AllowTcpForwarding=yes", "-o", "DisableForwarding=no").build()))
            .withExposedPorts(22).waitingFor(Wait.forListeningPort());

    @TempDir Path temp;

    @org.junit.jupiter.api.Test
    void requiresConfirmationAndKeepsTheSiblingOnTheSameTransportRunning() throws Exception {
        var registry = new SshForwardingRegistry();
        try (var target = new ServerSocket(0, 4, java.net.InetAddress.getByName(LOOPBACK));
             var spareA = new ServerSocket(0); var spareB = new ServerSocket(0)) {
            target.setSoTimeout(5_000);
            int first = spareA.getLocalPort();
            int second = spareB.getLocalPort();
            var a = new SshPortForwardingRule("first", SshPortForwardingKind.REMOTE, true,
                    LOOPBACK, first, LOOPBACK, target.getLocalPort());
            var b = new SshPortForwardingRule("second", SshPortForwardingKind.REMOTE, true,
                    LOOPBACK, second, LOOPBACK, target.getLocalPort());
            var connector = new ApacheMinaSshShellSessionConnector(clientFactory(), hostKeys(), registry);
            try (var shell = connector.connect(parameters(List.of(a, b)),
                    new cz.auderis.audatty.terminal.core.TerminalSize(80, 24), _ -> {})) {
                var traffic = new java.util.concurrent.FutureTask<>(() -> SERVER.execInContainer("python3", "-c", """
                        import socket, sys
                        with socket.create_connection(('127.0.0.1', int(sys.argv[1])), timeout=8) as a:
                            a.sendall(b'A')
                            with socket.create_connection(('127.0.0.1', int(sys.argv[2])), timeout=8) as b:
                                b.sendall(b'B')
                                assert a.recv(1) == b''
                                assert b.recv(1) == b'!'
                                b.sendall(b'?')
                        """, Integer.toString(first), Integer.toString(second)));
                Thread.startVirtualThread(traffic);
                try (var one = target.accept(); var two = target.accept()) {
                    one.setSoTimeout(5_000);
                    two.setSoTimeout(5_000);
                    int initial = one.getInputStream().read();
                    assertThat(initial).isIn((int) 'A', (int) 'B');
                    var sibling = initial == 'B' ? one : two;
                    var disabled = initial == 'A' ? one : two;
                    assertThat(two.getInputStream().read()).isEqualTo(initial == 'A' ? (int) 'B' : (int) 'A');
                    var row = registry.snapshot().stream().filter(item -> item.rule().name().equals("first")).findFirst().orElseThrow();
                    assertThat(row.metrics().connectedClients()).isEqualTo(1);
                    assertThat(registry.setEnabled(row.id(), row.generation(), false, false).join())
                            .isEqualTo(SshForwardingRegistry.ToggleResult.CONFIRM_CLIENTS);
                    assertThat(registry.setEnabled(row.id(), row.generation(), false, true).join())
                            .isEqualTo(SshForwardingRegistry.ToggleResult.CHANGED);
                    assertThat(disabled.getInputStream().read()).isEqualTo(-1);
                    sibling.getOutputStream().write('!');
                    assertThat(sibling.getInputStream().read()).isEqualTo((int) '?');
                    assertThat(traffic.get(5, java.util.concurrent.TimeUnit.SECONDS).getExitCode()).isZero();
                    assertThat(shell.state()).isEqualTo(SshConnectionState.CONNECTED);
                }
            }
            assertThat(registry.snapshot()).isEmpty();
        }
    }

    @org.junit.jupiter.api.Test
    void disablesAndEnablesTheSameRuntimeRuleWithoutClosingItsTransport() throws Exception {
        var registry = new SshForwardingRegistry();
        int listenPort = freePort();
        var rule = new SshPortForwardingRule("fixture", SshPortForwardingKind.LOCAL, true,
                LOOPBACK, listenPort, LOOPBACK, REMOTE_TARGET);
        try (var lease = connectionSetup().openForwarding(parameters(), rule, registry)) {
            var first = registry.snapshot().getFirst();
            exchangeFromLocal(rule.kind(), listenPort, registry);
            await(registry, 0, 5, 9);
            assertThat(registry.setEnabled(first.id(), first.generation(), false, false).join())
                    .isEqualTo(SshForwardingRegistry.ToggleResult.CHANGED);
            var disabled = registry.snapshot().getFirst();
            assertThat(disabled.state()).isEqualTo(SshForwardingRegistry.State.DISABLED);
            assertThat(disabled.metrics().sourceToTargetBytes()).isEqualTo(5);
            assertThat(lease.isOpen()).isTrue();
            assertThat(registry.setEnabled(first.id(), first.generation(), true, false).join())
                    .isEqualTo(SshForwardingRegistry.ToggleResult.STALE);
            assertThat(registry.setEnabled(disabled.id(), disabled.generation(), true, false).join())
                    .isEqualTo(SshForwardingRegistry.ToggleResult.CHANGED);
            var restored = registry.snapshot().getFirst();
            assertThat(restored.id()).isEqualTo(first.id());
            assertThat(restored.state()).isEqualTo(SshForwardingRegistry.State.ENABLED);
            assertThat(restored.metrics().targetToSourceBytes()).isEqualTo(9);
        }
        assertThat(registry.snapshot()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(SshPortForwardingKind.class)
    void countsOnlyForwardedPayloadInBothDirections(SshPortForwardingKind kind) throws Exception {
        var registry = new SshForwardingRegistry();
        var setup = connectionSetup();
        int listenPort = freePort();
        try (var localTarget = new ServerSocket(0, 4, java.net.InetAddress.getByName(LOOPBACK))) {
            int targetPort = kind == SshPortForwardingKind.REMOTE ? localTarget.getLocalPort() : REMOTE_TARGET;
            var rule = new SshPortForwardingRule("fixture", kind, true, LOOPBACK, listenPort, LOOPBACK, targetPort);
            try (var lease = setup.openForwarding(parameters(), rule, registry)) {
                assertThat(lease.isOpen()).isTrue();
                assertThat(registry.snapshot()).hasSize(1);
                if (kind == SshPortForwardingKind.REMOTE) exchangeFromRemote(localTarget, listenPort, registry);
                else exchangeFromLocal(kind, listenPort, registry);
                await(registry, 0, 5, 9);
            }
        }
        assertThat(registry.snapshot()).isEmpty();
    }

    private void exchangeFromLocal(SshPortForwardingKind kind, int listenPort, SshForwardingRegistry registry) throws Exception {
        var target = new java.util.concurrent.FutureTask<>(() -> SERVER.execInContainer("python3", "-c", """
                import socket
                with socket.socket() as listener:
                    listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                    listener.bind(('127.0.0.1', 18888))
                    listener.listen(3)
                    with listener.accept()[0] as client:
                        payload = client.makefile('rb').read(5)
                        if payload != b'12345': raise RuntimeError('Unexpected payload')
                        client.sendall(b'123456789')
                        client.recv(1)
                """));
        Thread.startVirtualThread(target);
        for (int attempt = 0; attempt < 40; attempt++) {
            if (SERVER.execInContainer("sh", "-c", "grep -i ':49C8 ' /proc/net/tcp | grep -q ' 0A '").getExitCode() == 0) break;
            Thread.sleep(50);
        }
        try (Socket socket = kind == SshPortForwardingKind.DYNAMIC
                ? new Socket(new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(LOOPBACK, listenPort)))
                : new Socket()) {
            socket.setSoTimeout(5_000);
            socket.connect(new InetSocketAddress(LOOPBACK, kind == SshPortForwardingKind.DYNAMIC ? REMOTE_TARGET : listenPort));
            socket.getOutputStream().write(new byte[]{'1','2','3','4','5'});
            assertThat(socket.getInputStream().readNBytes(9)).hasSize(9);
            await(registry, 1, 5, 9);
        }
        assertThat(target.get(5, java.util.concurrent.TimeUnit.SECONDS).getExitCode()).isZero();
    }

    private void exchangeFromRemote(ServerSocket target, int listenPort, SshForwardingRegistry registry) throws Exception {
        target.setSoTimeout(5_000);
        var caller = new java.util.concurrent.FutureTask<>(() -> SERVER.execInContainer("python3", "-c", """
                import socket, sys
                with socket.create_connection(('127.0.0.1', int(sys.argv[1])), timeout=5) as client:
                    client.sendall(b'12345')
                    assert client.makefile('rb').read(9) == b'123456789'
                    client.recv(1)
                """, Integer.toString(listenPort)));
        Thread.startVirtualThread(caller);
        try (var socket = target.accept()) {
            socket.setSoTimeout(5_000);
            assertThat(socket.getInputStream().readNBytes(5)).hasSize(5);
            socket.getOutputStream().write("123456789".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            await(registry, 1, 5, 9);
        }
        assertThat(caller.get(5, java.util.concurrent.TimeUnit.SECONDS).getExitCode()).isZero();
    }

    private static void await(SshForwardingRegistry registry, int clients, long forward, long reverse) throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            var counts = registry.snapshot().getFirst().metrics();
            if (counts.connectedClients() == clients && counts.sourceToTargetBytes() == forward
                    && counts.targetToSourceBytes() == reverse) return;
            Thread.sleep(20);
        }
        var counts = registry.snapshot().getFirst().metrics();
        assertThat(counts.connectedClients()).isEqualTo(clients);
        assertThat(counts.sourceToTargetBytes()).isEqualTo(forward);
        assertThat(counts.targetToSourceBytes()).isEqualTo(reverse);
    }

    private int freePort() throws Exception {
        try (var socket = new ServerSocket(0, 4, java.net.InetAddress.getByName(LOOPBACK))) {
            return socket.getLocalPort();
        }
    }

    private ApacheMinaSshConnectionSetup connectionSetup() {
        return new ApacheMinaSshConnectionSetup(clientFactory(), hostKeys());
    }

    private HostKeyPolicy hostKeys() {
        return new HostKeyPolicy(new FileKnownHostsStore(temp.resolve("known_hosts")), identity -> HostKeyDecision.TRUST_AND_STORE);
    }

    private SshClientFactory clientFactory() {
        return new SshClientFactory() {
            @Override protected HostConfigEntryResolver hostConfigResolver() { return HostConfigEntryResolver.EMPTY; }
        };
    }

    private SshConnectionParameters parameters() throws Exception {
        return parameters(List.of());
    }

    private SshConnectionParameters parameters(List<SshPortForwardingRule> rules) throws Exception {
        var key = temp.resolve("id_rsa");
        try (var resource = getClass().getResourceAsStream("/ssh/id_rsa_test")) {
            Files.copy(resource, key);
        }
        return new SshConnectionParameters(SERVER.getHost(), SERVER.getMappedPort(22), "fixture",
                new SshAuthentication.PublicKeyFile(key), null, null, rules);
    }
}
