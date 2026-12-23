package cz.auderis.audatty.ssh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;

import cz.auderis.audatty.ssh.guard.GuardLogin;
import cz.auderis.audatty.ssh.guard.GuardState;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;
import org.apache.sshd.client.keyverifier.AcceptAllServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.images.builder.Transferable;

/** Runs the server scripts of the lockout safety net against real SSH servers, with real logins. */
class LockoutGuardIT {
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String ACCOUNT = "ops";
    private static final String PASSWORD = "secret";
    private static final String BASE = "/var/lib/audatty-guard";
    private static final String SCRIPT = "/opt/audatty-guard.sh";
    /** Seconds until the restore. Long enough to make a change and look at it. */
    private static final int COUNTDOWN = 12;
    private static final Map<Server, GenericContainer<?>> SERVERS = new EnumMap<>(Server.class);
    private static final org.testcontainers.containers.Network NETWORK = org.testcontainers.containers.Network.newNetwork();
    private static SshClient client;
    @TempDir
    Path folder;

    enum Server {
        ALPINE_OPENRC("rc-service sshd restart", "rc-service sshd stop"),
        ALMALINUX_SYSTEMD("systemctl reset-failed sshd; systemctl restart sshd", "systemctl stop sshd"),
        UBUNTU_SOCKET("systemctl daemon-reload; systemctl stop ssh.service; systemctl reset-failed ssh.socket;"
                + " systemctl restart ssh.socket", "systemctl stop ssh.socket ssh.service");

        private final String restart;
        private final String stop;

        Server(String restart, String stop) {
            this.restart = restart;
            this.stop = stop;
        }
    }

    enum Change {
        CHANGED_PORT("echo 'Port 2222' > /etc/ssh/sshd_config.d/10-change.conf", true),
        STOPPED_INVALID("echo 'NoSuchOption yes' >> /etc/ssh/sshd_config", false),
        ACCOUNT_DENIED("echo 'DenyUsers ops' > /etc/ssh/sshd_config.d/10-change.conf", true),
        CONFIRMED("echo 'ClientAliveInterval 30' > /etc/ssh/sshd_config.d/10-change.conf", true),
        BROKEN_BASELINE("echo 'NoSuchOption yes' >> /etc/ssh/sshd_config", false);

        private final String command;
        private final boolean restart;

        Change(String command, boolean restart) {
            this.command = command;
            this.restart = restart;
        }
    }

    @BeforeAll
    static void startClient() {
        client = SshClient.setUpDefaultClient();
        client.setHostConfigEntryResolver(HostConfigEntryResolver.EMPTY);
        client.setServerKeyVerifier(AcceptAllServerKeyVerifier.INSTANCE);
        client.start();
    }

    @AfterAll
    static void stop() {
        client.stop();
        SERVERS.values().forEach(GenericContainer::stop);
        NETWORK.close();
    }

    static Stream<Arguments> cases() {
        return Stream.concat(
                Stream.of(Server.ALPINE_OPENRC, Server.ALMALINUX_SYSTEMD)
                        .flatMap(server -> EnumSet.allOf(Change.class).stream().map(change -> Arguments.of(server, change))),
                Stream.of(Arguments.of(Server.UBUNTU_SOCKET, Change.CHANGED_PORT)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("cases")
    void shouldRestoreUnlessConfirmed(Server kind, Change change) throws Exception {
        var server = server(kind);
        reset(server, kind);
        var id = newId();
        try (var existing = login(server, 22)) {
            if (change == Change.BROKEN_BASELINE) {
                shell(server, change.command);
                var refused = exec(existing, arm(id));

                assertThat(refused.exit()).isNotZero();
                assertThat(refused.output()).contains("GUARD_BASELINE_INVALID");
                assertThat(status(server, id)).contains(";refused;GUARD_BASELINE_INVALID;ssh;");
                assertThat(shell(server, "ls " + BASE + "/" + id)).isEqualTo("status\n");
                return;
            }
            var armed = exec(existing, arm(id));
            assertThat(armed.exit()).as(armed.output()).isZero();
            assertThat(status(server, id)).contains(";armed;-;ssh;");
            if (kind == Server.ALMALINUX_SYSTEMD) {
                assertThat(armed.output()).contains("not protected, included from /etc/crypto-policies/");
            }

            shell(server, change.command);
            shell(server, change.restart ? kind.restart : kind.stop);

            switch (change) {
                case CHANGED_PORT -> {
                    assertThat(canLogin(server, 22)).isFalse();
                    awaitLogin(server, 2222);
                }
                case STOPPED_INVALID, ACCOUNT_DENIED -> assertThat(canLogin(server, 22)).isFalse();
                default -> {
                    awaitLogin(server, 22);
                    try (var fresh = login(server, 22)) {
                        var link = BASE + "/" + id + "/link/";
                        assertThat(exec(fresh, "mv -T " + link + "pending " + link + "kept").exit()).isZero();
                    }
                }
            }

            if (change == Change.CONFIRMED) {
                Thread.sleep(Duration.ofSeconds(COUNTDOWN + 2));
                assertThat(status(server, id)).contains(";kept;-;ssh;");
                assertThat(shell(server, "cat /etc/ssh/sshd_config.d/10-change.conf")).isEqualTo("ClientAliveInterval 30\n");
            } else {
                awaitStatus(server, id, "restored");
                awaitLogin(server, 22);
                assertThat(canLogin(server, 2222)).isFalse();
                assertThat(shell(server, "cat /etc/ssh/sshd_config; ls -A /etc/ssh/sshd_config.d"))
                        .doesNotContain("NoSuchOption").doesNotContain("10-change.conf");
                assertThat(shell(server, "find " + BASE + "/" + id + "/rejected -type f -exec cat {} +"))
                        .containsPattern("NoSuchOption|Port 2222|DenyUsers");
            }
            assertThat(exec(existing, "id -un").output()).isEqualTo(ACCOUNT + "\n");
        }
    }

    static Stream<Server> serviceManagers() {
        return Stream.of(Server.ALPINE_OPENRC, Server.ALMALINUX_SYSTEMD);
    }

    @ParameterizedTest
    @MethodSource("serviceManagers")
    void restoresAfterTheClientIsGone(Server kind) throws Exception {
        var server = server(kind);
        reset(server, kind);
        var id = newId();
        try (var existing = login(server, 22)) {
            assertThat(exec(existing, arm(id)).exit()).isZero();
        }

        shell(server, Change.ACCOUNT_DENIED.command);
        shell(server, kind.restart);

        awaitStatus(server, id, "restored");
        awaitLogin(server, 22);
    }

    @ParameterizedTest
    @MethodSource("serviceManagers")
    void confirmsAChangedPortThroughANewLogin(Server kind) throws Exception {
        var server = server(kind);
        reset(server, kind);
        var id = newId();
        var guard = guard();
        try (var existing = login(server, 22)) {
            var fingerprint = KeyUtils.getFingerPrint(existing.getServerKey());
            assertThat(exec(existing, arm(id)).exit()).isZero();
            assertThat(guard.run(parameters(server, 22), fingerprint, id, GuardLogin.Action.READ, () -> true))
                    .isInstanceOfSatisfying(GuardState.Armed.class,
                            armed -> assertThat(armed.remaining()).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(COUNTDOWN)));

            shell(server, Change.CHANGED_PORT.command);
            shell(server, kind.restart);
            awaitLogin(server, 2222);

            assertThatIOException().isThrownBy(() -> guard.run(parameters(server, 22), fingerprint, id,
                    GuardLogin.Action.KEEP, () -> true));
            assertThat(guard.run(parameters(server, 2222), fingerprint, id, GuardLogin.Action.KEEP, () -> true))
                    .isEqualTo(new GuardState.Kept());
            Thread.sleep(Duration.ofSeconds(COUNTDOWN + 2));
            assertThat(status(server, id)).contains(";kept;");
            assertThat(shell(server, "cat /etc/ssh/sshd_config.d/10-change.conf")).isEqualTo("Port 2222\n");
        }
    }

    @ParameterizedTest
    @MethodSource("serviceManagers")
    void restoresOnRequestAndAnswersOnlyForTheSessionKey(Server kind) throws Exception {
        var server = server(kind);
        reset(server, kind);
        var id = newId();
        var guard = guard();
        try (var existing = login(server, 22)) {
            var fingerprint = KeyUtils.getFingerPrint(existing.getServerKey());
            assertThat(exec(existing, arm(id)).exit()).isZero();
            shell(server, Change.CONFIRMED.command);

            assertThatIOException().isThrownBy(() -> guard.run(parameters(server, 22), "SHA256:" + "A".repeat(43), id,
                    GuardLogin.Action.RESTORE, () -> true));
            assertThat(status(server, id)).contains(";armed;");
            assertThat(guard.activeId(parameters(server, 22), fingerprint, () -> true)).contains(id);
            assertThat(guard.run(parameters(server, 22), fingerprint, newId(), GuardLogin.Action.READ, () -> true))
                    .isEqualTo(new GuardState.NotFound());
            assertThat(guard.run(parameters(server, 22), fingerprint, id, GuardLogin.Action.RESTORE, () -> true))
                    .isEqualTo(new GuardState.Restored());
            assertThat(shell(server, "ls -A /etc/ssh/sshd_config.d")).doesNotContain("10-change.conf");
            assertThat(guard.run(parameters(server, 22), fingerprint, id, GuardLogin.Action.KEEP, () -> true))
                    .isEqualTo(new GuardState.Restored());
        }
    }

    /**
     * A firewall manager and the commands that change it.
     * The state holds the loaded rules and the saved files, so a restore must bring back both.
     */
    enum Firewall {
        NFTABLES("nft", "firewall-nftables.sh", List.of(Server.ALPINE_OPENRC, Server.ALMALINUX_SYSTEMD),
                "nft add table inet base && nft add chain inet base in '{ type filter hook input priority 0; }'"
                        + " && nft add rule inet base in tcp dport 22 accept",
                "nft insert rule inet base in tcp dport 22 drop",
                "printf '%s\\n' 'table inet on {' 'chain in { type filter hook input priority 0; policy drop;"
                        + " ct state established,related accept; }' '}' > /etc/nftables.conf && nft -f /etc/nftables.conf",
                "nft add rule inet base in tcp dport 8080 accept", "dport 8080",
                "iptables -A INPUT -m recent --name audatty --set -j ACCEPT",
                "nft list ruleset; cat /etc/nftables.conf 2>/dev/null || true",
                "nft flush ruleset; rm -f /etc/nftables.conf"),
        UFW("ufw", "firewall-ufw.sh", List.of(Server.ALPINE_OPENRC, Server.UBUNTU_SOCKET),
                "ufw allow 22/tcp && ufw --force enable",
                "ufw deny 22/tcp",
                "ufw --force enable",
                "ufw allow 8080/tcp", "8080",
                "ufw allow 22/tcp && ufw --force enable"
                        + " && sed -i 's/^COMMIT/-A ufw-nosuchchain -j ACCEPT\\nCOMMIT/' /etc/ufw/before.rules",
                "ufw status; cat /etc/ufw/user.rules /etc/ufw/ufw.conf /etc/default/ufw",
                "ufw disable >/dev/null; rm -rf /etc/ufw; cp -a /root/baseline-ufw /etc/ufw"),
        FIREWALLD("firewalld", "firewall-firewalld.sh", List.of(Server.ALMALINUX_SYSTEMD),
                Firewalld.START,
                "firewall-cmd --permanent --zone=public --remove-service=ssh && firewall-cmd --reload",
                "firewall-offline-cmd --zone=public --remove-service-from-zone=ssh && " + Firewalld.START,
                "firewall-cmd --permanent --add-port=8080/tcp && firewall-cmd --reload", "8080/tcp",
                "echo '<zone>' > /etc/firewalld/zones/public.xml",
                "firewall-cmd --state 2>&1; firewall-cmd --list-all-zones 2>&1;"
                        + " cat /etc/firewalld/zones/*.xml 2>/dev/null; true",
                Firewalld.STOP + "; rm -rf /etc/firewalld; cp -a /root/baseline-firewalld /etc/firewalld");

        private final String kind;
        private final String script;
        private final List<Server> servers;
        private final String active;
        private final String block;
        private final String turnOn;
        private final String add;
        private final String added;
        private final String unloadable;
        private final String state;
        private final String reset;

        Firewall(String kind, String script, List<Server> servers, String active, String block, String turnOn,
                 String add, String added, String unloadable, String state, String reset) {
            this.kind = kind;
            this.script = script;
            this.servers = servers;
            this.active = active;
            this.block = block;
            this.turnOn = turnOn;
            this.add = add;
            this.added = added;
            this.unloadable = unloadable;
            this.state = state;
            this.reset = reset;
        }

        private String path() {
            return "/opt/audatty-guard-" + kind + ".sh";
        }
    }

    private static final class Firewalld {
        static final String START = "systemctl start firewalld && firewall-cmd --state >/dev/null";
        static final String STOP = "systemctl stop firewalld";
    }

    enum Rules { BLOCK_NEW_LOGINS, TURNED_ON_WITHOUT_SSH, ADDED_AND_CONFIRMED, CURRENT_NOT_LOADABLE }

    @ParameterizedTest
    @EnumSource(value = Server.class, names = "ALMALINUX_SYSTEMD")
    void shouldRefuseFirewalldWithRulesThatAreNotPermanent(Server kind) throws Exception {
        var firewall = Firewall.FIREWALLD;
        var server = server(kind);
        reset(server, kind);
        server.copyFileToContainer(Transferable.of(script(firewall.script).getBytes(StandardCharsets.UTF_8), 0644),
                firewall.path());
        shell(server, firewall.reset);
        var id = newId();
        try (var existing = login(server, 22)) {
            shell(server, firewall.active + " && firewall-cmd --add-port=8080/tcp");

            var refused = exec(existing, "sudo sh " + firewall.path() + " arm " + id + " " + firewall.kind + " "
                    + COUNTDOWN + " " + ACCOUNT);

            assertThat(refused.exit()).as(refused.output()).isNotZero();
            assertThat(refused.output()).contains("GUARD_RULES_NOT_PERMANENT", "--runtime-to-permanent");
            assertThat(shell(server, "ls " + BASE + "/" + id)).isEqualTo("status\n");
        } finally {
            shell(server, firewall.reset);
        }
    }

    static Stream<Arguments> firewalls() {
        return EnumSet.allOf(Firewall.class).stream().flatMap(firewall -> firewall.servers.stream().flatMap(server ->
                EnumSet.allOf(Rules.class).stream().map(rules -> Arguments.of(firewall, server, rules))));
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("firewalls")
    void shouldRestoreTheFirewallUnlessConfirmed(Firewall firewall, Server kind, Rules rules) throws Exception {
        var server = server(kind);
        reset(server, kind);
        server.copyFileToContainer(Transferable.of(script(firewall.script).getBytes(StandardCharsets.UTF_8), 0644),
                firewall.path());
        shell(server, firewall.reset);
        var id = newId();
        var arm = "sudo sh " + firewall.path() + " arm " + id + " " + firewall.kind + " " + COUNTDOWN + " " + ACCOUNT;
        try (var existing = login(server, 22)) {
            if (rules == Rules.CURRENT_NOT_LOADABLE) {
                shell(server, firewall.unloadable);
                var refused = exec(existing, arm);

                assertThat(refused.exit()).as(refused.output()).isNotZero();
                assertThat(refused.output()).contains("GUARD_BASELINE_INVALID");
                assertThat(shell(server, "ls " + BASE + "/" + id)).isEqualTo("status\n");
                return;
            }
            if (rules != Rules.TURNED_ON_WITHOUT_SSH) shell(server, firewall.active);
            var before = shell(server, firewall.state);
            var armed = exec(existing, arm);
            assertThat(armed.exit()).as(armed.output()).isZero();
            assertThat(status(server, id)).contains(";armed;-;" + firewall.kind + ";");

            if (rules == Rules.ADDED_AND_CONFIRMED) {
                shell(server, firewall.add);
                try (var fresh = login(server, 22)) {
                    var link = BASE + "/" + id + "/link/";
                    assertThat(exec(fresh, "mv -T " + link + "pending " + link + "kept").exit()).isZero();
                }
                Thread.sleep(Duration.ofSeconds(COUNTDOWN + 2));
                assertThat(status(server, id)).contains(";kept;");
                assertThat(shell(server, firewall.state)).contains(firewall.added);
            } else {
                shell(server, rules == Rules.BLOCK_NEW_LOGINS ? firewall.block : firewall.turnOn);
                assertThat(canLogin(server, 22)).isFalse();
                awaitStatus(server, id, "restored");
                awaitLogin(server, 22);
                assertThat(shell(server, firewall.state)).isEqualTo(before);
            }
        } finally {
            shell(server, firewall.reset);
        }
    }

    enum OverBastion { READ_AND_KEEP, MISSED_DEADLINE, CHANGED_BASTION_KEY }

    @ParameterizedTest
    @EnumSource(OverBastion.class)
    void followsTheCountdownOverAReviewedRoute(OverBastion scenario) throws Exception {
        var server = server(Server.ALPINE_OPENRC);
        reset(server, Server.ALPINE_OPENRC);
        var id = newId();
        var guard = guard();
        try (var bastion = bastion(); var existing = login(server, 22)) {
            var fingerprint = KeyUtils.getFingerPrint(existing.getServerKey());
            var bastionFingerprint = pin(bastion);
            assertThat(exec(existing, arm(id)).exit()).isZero();

            var route = routed(bastion, bastionFingerprint, fingerprint, 22);
            assertThat(guard.run(route, fingerprint, id, GuardLogin.Action.READ, () -> true))
                    .isInstanceOf(GuardState.Armed.class);
            switch (scenario) {
                case READ_AND_KEEP -> {
                    shell(server, Change.CHANGED_PORT.command);
                    shell(server, Server.ALPINE_OPENRC.restart);
                    awaitLogin(server, 2222);
                    assertThat(guard.run(routed(bastion, bastionFingerprint, fingerprint, 2222), fingerprint, id,
                            GuardLogin.Action.KEEP, () -> true)).isEqualTo(new GuardState.Kept());
                    Thread.sleep(Duration.ofSeconds(COUNTDOWN + 2));
                    assertThat(status(server, id)).contains(";kept;");
                }
                case MISSED_DEADLINE -> {
                    shell(server, Change.ACCOUNT_DENIED.command);
                    shell(server, Server.ALPINE_OPENRC.restart);
                    assertThatIOException().isThrownBy(() -> guard.run(route, fingerprint, id, GuardLogin.Action.KEEP,
                            () -> true));
                    awaitStatus(server, id, "restored");
                    awaitLogin(server, 22);
                    assertThat(guard.run(route, fingerprint, id, GuardLogin.Action.READ, () -> true))
                            .isEqualTo(new GuardState.Restored());
                }
                case CHANGED_BASTION_KEY -> {
                    shell(bastion, "rm /etc/ssh/ssh_host_* && ssh-keygen -A && rc-service sshd restart");
                    awaitLogin(bastion, 22);
                    assertThatIOException().isThrownBy(() -> guard.run(route, fingerprint, id, GuardLogin.Action.KEEP,
                            () -> true));
                    assertThat(status(server, id)).contains(";armed;");
                }
            }
        }
    }

    /** A second server of its own, which the route crosses to reach the others by their network names. */
    private static GenericContainer<?> bastion() throws Exception {
        @SuppressWarnings("resource")
        var bastion = new GenericContainer<>(image(Server.ALPINE_OPENRC)).withExposedPorts(22).withNetwork(NETWORK)
                .withCreateContainerCmdModifier(command -> command.getHostConfig().withInit(true))
                .waitingFor(org.testcontainers.containers.wait.strategy.Wait.forSuccessfulCommand("true"));
        bastion.start();
        awaitLogin(bastion, 22);
        // The first value of an option wins, so the line goes to the top.
        shell(bastion, "sed -i '1i AllowTcpForwarding yes' /etc/ssh/sshd_config && rc-service sshd restart");
        awaitLogin(bastion, 22);
        return bastion;
    }

    /** Saves the host pin of the bastion, as the operator did when the routed session first connected. */
    private String pin(GenericContainer<?> bastion) throws IOException {
        try (var session = login(bastion, 22)) {
            var key = session.getServerKey();
            var saving = new HostKeyPolicy(new FileKnownHostsStore(folder.resolve("known_hosts")),
                    identity -> HostKeyDecision.TRUST_AND_STORE);
            assertThat(saving.verify(bastion.getHost(), bastion.getMappedPort(22), key).accepted()).isTrue();
            return KeyUtils.getFingerPrint(key);
        }
    }

    private static SshConnectionParameters routed(GenericContainer<?> bastion, String bastionFingerprint,
                                                  String fingerprint, int port) {
        var authentication = new SshAuthentication.Password(PASSWORD.toCharArray());
        var hop = new SshReviewedRoute.Hop(bastion.getHost(), bastion.getMappedPort(22), ACCOUNT, bastionFingerprint,
                new SshAuthentication.Password(PASSWORD.toCharArray()));
        var destination = new SshReviewedRoute.Hop(alias(Server.ALPINE_OPENRC), port, ACCOUNT, fingerprint,
                authentication);
        return new SshConnectionParameters(destination.host(), port, ACCOUNT, authentication, null, null, List.of(),
                new SshReviewedRoute("bastion", List.of(hop), destination, () -> true));
    }

    private static String alias(Server kind) {
        return kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    private GuardLogin guard() {
        var clients = new SshClientFactory() {
            @Override
            protected HostConfigEntryResolver hostConfigResolver() {
                return HostConfigEntryResolver.EMPTY;
            }
        };
        return new GuardLogin(clients, new HostKeyPolicy(new FileKnownHostsStore(folder.resolve("known_hosts")), identity -> {
            throw new AssertionError("A new login never offers a host key");
        }));
    }

    private static SshConnectionParameters parameters(GenericContainer<?> server, int port) {
        return new SshConnectionParameters(server.getHost(), server.getMappedPort(port), ACCOUNT,
                new SshAuthentication.Password(PASSWORD.toCharArray()), null, null, List.of());
    }

    private static String arm(String id) {
        return "sudo sh " + SCRIPT + " arm " + id + " ssh " + COUNTDOWN + " " + ACCOUNT;
    }

    private static String newId() {
        var bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static String script(String kind) throws IOException {
        var folder = Path.of(System.getProperty("audatty.guard.scripts"));
        var script = new StringBuilder();
        for (var part : List.of("restore-common.sh", kind, "runner.sh", "arm.sh")) {
            script.append(Files.readString(folder.resolve(part)).replace("\r\n", "\n"));
        }
        return script.toString();
    }

    private static GenericContainer<?> server(Server kind) throws Exception {
        var running = SERVERS.get(kind);
        if (running != null) return running;
        @SuppressWarnings("resource")
        var container = new GenericContainer<>(image(kind)).withExposedPorts(22, 2222)
                .withNetwork(NETWORK).withNetworkAliases(alias(kind))
                .waitingFor(org.testcontainers.containers.wait.strategy.Wait.forSuccessfulCommand("true"));
        // Firewall rules apply to the network of the container only, never to the host.
        container.withCreateContainerCmdModifier(command -> command.getHostConfig()
                .withCapAdd(com.github.dockerjava.api.model.Capability.NET_ADMIN));
        if (kind == Server.ALPINE_OPENRC) {
            // Stopped daemons must be reaped, or OpenRC waits for them in vain.
            container.withCreateContainerCmdModifier(command -> command.getHostConfig().withInit(true));
        } else {
            container.withEnv("container", "docker")
                    .withTmpFs(Map.of("/run", "rw,exec", "/tmp", "rw,exec", "/run/lock", "rw"))
                    .withCreateContainerCmdModifier(command -> command.getHostConfig()
                            .withSecurityOpts(List.of("writable-cgroups=true")));
        }
        container.start();
        container.copyFileToContainer(Transferable.of(script("ssh-server.sh").getBytes(StandardCharsets.UTF_8), 0644), SCRIPT);
        awaitLogin(container, 22);
        shell(container, "mkdir -p /root/baseline && cp -a /etc/ssh/sshd_config /etc/ssh/sshd_config.d /root/baseline/");
        shell(container, "if [ -d /etc/ufw ]; then cp -a /etc/ufw /root/baseline-ufw; fi");
        shell(container, "if [ -d /etc/firewalld ]; then cp -a /etc/firewalld /root/baseline-firewalld; fi");
        SERVERS.put(kind, container);
        return container;
    }

    private static ImageFromDockerfile image(Server kind) {
        var sudo = " && printf '%s\\n' 'ops ALL=(ALL) NOPASSWD: ALL' > /etc/sudoers.d/ops && chmod 440 /etc/sudoers.d/ops"
                + " && echo 'ops:secret' | chpasswd && ssh-keygen -A";
        return new ImageFromDockerfile("audatty-lockout-guard-" + kind.name().toLowerCase(java.util.Locale.ROOT), false)
                .withDockerfileFromBuilder(builder -> {
                    switch (kind) {
                        case ALPINE_OPENRC -> builder.from("alpine:3.20")
                                .run("apk add --no-cache openssh-server openrc sudo nftables iptables ip6tables ufw")
                                .run("adduser -D -s /bin/sh ops" + sudo
                                        + " && sed -i 's/#rc_sys=\"\"/rc_sys=\"docker\"/' /etc/rc.conf"
                                        + " && sed -i '$a PasswordAuthentication yes' /etc/ssh/sshd_config")
                                .cmd("sh", "-c", "mkdir -p /run/openrc && touch /run/openrc/softlevel"
                                        + " && openrc default && rc-service sshd start; exec sleep infinity");
                        case ALMALINUX_SYSTEMD -> builder.from("almalinux:9")
                                .run("dnf install -y openssh-server sudo findutils nftables iptables-nft firewalld && dnf clean all && systemctl disable firewalld")
                                .run("useradd -m -s /bin/sh ops" + sudo + " && systemctl enable sshd")
                                .cmd("/lib/systemd/systemd", "--system");
                        case UBUNTU_SOCKET -> builder.from("ubuntu:24.04")
                                .run("apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y"
                                        + " --no-install-recommends systemd systemd-sysv openssh-server sudo ufw iptables"
                                        + " && rm -rf /var/lib/apt/lists/*")
                                .run("useradd -m -s /bin/sh ops" + sudo
                                        + " && systemctl disable ssh.service && systemctl enable ssh.socket")
                                .cmd("/lib/systemd/systemd", "--system");
                    }
                    builder.build();
                });
    }

    private static void reset(GenericContainer<?> server, Server kind) throws Exception {
        shell(server, "for process in /proc/[0-9]*; do"
                + " if tr '\\000' ' ' < $process/cmdline 2>/dev/null | grep -q '[g]uard.sh run '; then"
                + " kill -9 ${process#/proc/}; fi; done;"
                + " rm -rf " + BASE + " /etc/ssh/sshd_config /etc/ssh/sshd_config.d;"
                + " cp -a /root/baseline/sshd_config /root/baseline/sshd_config.d /etc/ssh/");
        shell(server, kind.restart);
        awaitLogin(server, 22);
    }

    private static String shell(GenericContainer<?> server, String command) throws Exception {
        var result = server.execInContainer("sh", "-c", command);
        assertThat(result.getExitCode()).as(command + "\n" + result.getStderr()).isZero();
        return result.getStdout();
    }

    private static String status(GenericContainer<?> server, String id) throws Exception {
        return shell(server, "cat " + BASE + "/" + id + "/status");
    }

    private static void awaitStatus(GenericContainer<?> server, String id, String state) throws Exception {
        var deadline = System.nanoTime() + Duration.ofSeconds(COUNTDOWN + 30).toNanos();
        var status = status(server, id);
        while (!status.contains(";" + state + ";") && System.nanoTime() < deadline) {
            Thread.sleep(Duration.ofSeconds(1));
            status = status(server, id);
        }
        assertThat(status).as(shell(server, "cat " + BASE + "/" + id + "/run/restore.log 2>/dev/null || true"))
                .contains(";" + state + ";");
    }

    private static ClientSession login(GenericContainer<?> server, int port) throws IOException {
        var session = client.connect(ACCOUNT, server.getHost(), server.getMappedPort(port)).verify(TIMEOUT).getSession();
        try {
            session.addPasswordIdentity(PASSWORD);
            session.auth().verify(TIMEOUT);
            return session;
        } catch (IOException failure) {
            session.close(true);
            throw failure;
        }
    }

    private static boolean canLogin(GenericContainer<?> server, int port) {
        try (var session = login(server, port)) {
            return true;
        } catch (IOException refused) {
            return false;
        }
    }

    private static void awaitLogin(GenericContainer<?> server, int port) throws Exception {
        var deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!canLogin(server, port) && System.nanoTime() < deadline) {
            Thread.sleep(Duration.ofSeconds(1));
        }
        assertThat(canLogin(server, port)).as("login on port " + port).isTrue();
    }

    private record Result(int exit, String output) {}

    private static Result exec(ClientSession session, String command) throws IOException {
        var output = new ByteArrayOutputStream();
        try (var channel = session.createExecChannel(command)) {
            channel.setOut(output);
            channel.setErr(output);
            channel.open().verify(TIMEOUT);
            var events = channel.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), Duration.ofSeconds(40));
            assertThat(events).as(command).contains(ClientChannelEvent.CLOSED);
            var exit = channel.getExitStatus();
            return new Result(exit == null ? -1 : exit, output.toString(StandardCharsets.UTF_8));
        }
    }
}
