package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.devjob.SshDevJobConnector;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Event;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Kind;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Request;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

@Testcontainers
class SshDevJobIntegrationTest {
    @Container
    private static final GenericContainer<?> SERVER = new GenericContainer<>(new ImageFromDockerfile()
            .withFileFromClasspath("runner.py", "devjob/runner.py")
            .withFileFromClasspath("prepare.sh", "devjob/prepare.sh")
            .withFileFromClasspath("test.sh", "devjob/test.sh")
            .withFileFromClasspath("authorized_keys", "ssh/authorized_keys")
            .withDockerfileFromBuilder(builder -> builder.from("alpine:3.20")
                    .run("apk add --no-cache openssh-server bash python3")
                    .run("adduser -D -s /bin/bash fixture && passwd -d fixture && ssh-keygen -A && mkdir -p /run/sshd")
                    .run("mkdir -p /opt/audatty-dev/workspace/sub /home/fixture/.ssh")
                    .copy("runner.py", "/opt/audatty-dev/runner.py")
                    .copy("prepare.sh", "/opt/audatty-dev/prepare.sh")
                    .copy("test.sh", "/opt/audatty-dev/test.sh")
                    .copy("authorized_keys", "/home/fixture/.ssh/authorized_keys")
                    .run("chown -R fixture:fixture /home/fixture /opt/audatty-dev/workspace/sub && chmod 700 /home/fixture/.ssh"
                            + " && chmod 600 /home/fixture/.ssh/authorized_keys")
                    .cmd("/usr/sbin/sshd", "-D", "-e", "-o", "PubkeyAcceptedAlgorithms=+ssh-rsa")
                    .build())).withExposedPorts(22).waitingFor(Wait.forListeningPort());

    @TempDir Path temp;

    @Test
    @Timeout(40)
    void runsFramedRecipesWithoutTouchingTheHumanShellOrItsHistory() throws Exception {
        var keyPath = temp.resolve("id_rsa");
        try (var resource = getClass().getResourceAsStream("/ssh/id_rsa_test")) {
            Files.copy(resource, keyPath);
        }
        var keys = new HostKeyPolicy(new FileKnownHostsStore(temp.resolve("known_hosts")),
                identity -> HostKeyDecision.TRUST_AND_STORE);
        var clients = new SshClientFactory() {
            @Override protected HostConfigEntryResolver hostConfigResolver() { return HostConfigEntryResolver.EMPTY; }
        };
        var parameters = new SshConnectionParameters(SERVER.getHost(), SERVER.getMappedPort(22), "fixture",
                new SshAuthentication.PublicKeyFile(keyPath), null, null, List.of());
        assertThat(SERVER.execInContainer("sh", "-c",
                "printf 'human-before\\n' > /home/fixture/.bash_history && chown fixture /home/fixture/.bash_history")
                .getExitCode()).isZero();
        var shell = new ApacheMinaSshShellSessionConnector(clients, keys);
        var connector = new SshDevJobConnector(new ApacheMinaSshConnectionSetup(clients, keys));
        try (var human = shell.connect(parameters, new TerminalSize(80, 24), ignored -> {})) {
            String pin = human.connectionBinding().orElseThrow().hostKey().identity().keyDetails().fingerprint();
            assertThatThrownBy(() -> connector.open(parameters, "SHA256:incorrect-fixture-pin", () -> true))
                    .isInstanceOf(java.io.IOException.class);
            try (var job = connector.open(parameters, pin, () -> true)) {
                job.send(request("hello", "HELLO", "", "sub"));
                assertThat(job.read().kind()).isEqualTo(Kind.READY);
                job.send(request("prepare", "RUN", "fixture-prepare", ""));
                var first = completion(job);
                assertThat(first).anySatisfy(event -> {
                    assertThat(event.kind()).isEqualTo(Kind.STDOUT);
                    assertThat(event.text()).contains("agent-fixture", "/opt/audatty-dev/workspace/sub");
                });
                assertThat(first.getLast().exitStatus()).isZero();
                job.send(request("test", "RUN", "fixture-test", ""));
                var second = completion(job);
                assertThat(second).anySatisfy(event -> {
                    assertThat(event.kind()).isEqualTo(Kind.STDERR);
                    assertThat(event.text()).contains("fixture diagnostic");
                });
                assertThat(second.getLast().hasFinalCounts()).isTrue();
                assertThat(second.getLast().stderrBytes()).isPositive();
                job.send(request("repeat", "RUN", "fixture-test", ""));
                var repeated = completion(job);
                assertThat(repeated.getLast().exitStatus()).isZero();
                assertThat(repeated.stream().filter(event -> event.kind() == Kind.STDOUT).map(Event::text))
                        .anyMatch(text -> text.contains("/opt/audatty-dev/workspace/sub"));
                assertThat(SERVER.execInContainer("cat", "/opt/audatty-dev/workspace/sub/.fixture-workspace-marker")
                        .getStdout()).contains("fixture-workspace");
                assertThat(SERVER.execInContainer("touch", "/opt/audatty-dev/workspace/sub/.fixture-input-unavailable")
                        .getExitCode()).isZero();
                job.send(request("blocked", "RUN", "fixture-test", ""));
                var blocked = completion(job).getLast();
                assertThat(blocked.kind()).isEqualTo(Kind.BLOCKED);
                assertThat(blocked.exitStatus()).isNull();
                assertThat(blocked.cause()).isEqualTo("UNSUPPORTED_INPUT");
                assertThat(SERVER.execInContainer("sh", "-c", "rm -f /opt/audatty-dev/workspace/sub/.fixture-input-unavailable"
                        + " && touch /opt/audatty-dev/workspace/sub/.fixture-hold").getExitCode()).isZero();
                job.send(request("hold", "RUN", "fixture-test", ""));
                assertThat(job.read().kind()).isEqualTo(Kind.STARTED);
                job.send(request("hold", "STOP", "", ""));
                var stopped = job.read();
                assertThat(stopped.kind()).isEqualTo(Kind.CANCELLED);
                assertThat(stopped.operationId()).isEqualTo("hold");
                assertThat(stopped.hasFinalCounts()).isTrue();
                assertThat(stopped.exitStatus()).isNull();
                human.write("history -s human-after; history -w\r".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                var saved = SERVER.execInContainer("sh", "-c",
                        "for step in 1 2 3 4 5; do grep -q '^human-after$' /home/fixture/.bash_history && exit 0; sleep 0.2; done; exit 1");
                assertThat(saved.getExitCode()).isZero();
            }
        }
        var history = SERVER.execInContainer("cat", "/home/fixture/.bash_history").getStdout();
        assertThat(history).contains("human-before", "human-after").doesNotContain("agent-fixture");
    }

    private static Request request(String id, String kind, String recipe, String directory) {
        return new Request(2, "fixture", id, kind, recipe, directory);
    }

    private static List<Event> completion(SshDevJobConnector.Channel job) throws Exception {
        var events = new ArrayList<Event>();
        while (events.size() < 40) {
            var event = job.read();
            events.add(event);
            if (event.kind() == Kind.COMPLETED || event.kind() == Kind.BLOCKED) return events;
        }
        throw new AssertionError("No final fixture frame arrived");
    }
}
