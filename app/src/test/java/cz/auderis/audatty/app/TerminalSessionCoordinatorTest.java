package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionShellState;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.SwingUtilities;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal session coordinator test behavior for desktop application code.
 */

class TerminalSessionCoordinatorTest {

    @ParameterizedTest
    @CsvSource({"1", "16"})
    void shouldOnlyNotifyStatusListenersWhenOutputChangesScreenMode(int chunks) throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(40, 2), 10));
        List<TerminalSessionStatus> statuses = new ArrayList<>();
        CountDownLatch endOfOutput = new CountDownLatch(1);
        panel.addTitleListener(title -> endOfOutput.countDown());
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.setStatusConsumer(statuses::add);
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            SwingUtilities.invokeAndWait(() -> {
                statuses.clear();
                connector.listener.onEvent(SshShellSessionEvent.output("\u001B[?1049h".getBytes(StandardCharsets.UTF_8)));
                for (int index = 0; index < chunks; index++) {
                    connector.listener.onEvent(SshShellSessionEvent.output(new byte[] {'x'}));
                }
                connector.listener.onEvent(SshShellSessionEvent.output("\u001B]2;done\u0007".getBytes(StandardCharsets.US_ASCII)));
            });

            assertThat(endOfOutput.await(5, TimeUnit.SECONDS)).isTrue();
            SwingUtilities.invokeAndWait(() -> {
                assertThat(panel.visibleText()).startsWith("x".repeat(chunks));
                assertThat(statuses).singleElement().satisfies(status -> assertThat(status.alternateScreen()).isTrue());
            });
        }
    }

    @Test
    void shouldFinishDeliveringLargeOutputInOrderAcrossEdtTurns() throws Exception {
        FakeConnector connector = new FakeConnector();
        TerminalScreen screen = new TerminalScreen(new TerminalSize(40, 2), 256);
        TerminalPanel panel = new TerminalPanel(screen);
        CountDownLatch endOfOutput = new CountDownLatch(1);
        panel.addTitleListener(title -> {
            if (title.equals("done")) {
                endOfOutput.countDown();
            }
        });
        try (TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector)) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
            StringBuilder output = new StringBuilder();
            for (int line = 1; line <= 200; line++) {
                output.append(line).append("\r\n");
            }
            for (byte value : output.toString().getBytes(StandardCharsets.US_ASCII)) {
                connector.listener.onEvent(SshShellSessionEvent.output(new byte[] {value}));
            }
            connector.listener.onEvent(SshShellSessionEvent.output("tail\u001B]2;done\u0007".getBytes(StandardCharsets.US_ASCII)));

            assertThat(endOfOutput.await(5, TimeUnit.SECONDS)).isTrue();
            List<String> displayed = new ArrayList<>();
            SwingUtilities.invokeAndWait(() -> {
                for (int line = 0; line <= 200; line++) {
                    displayed.add(screen.absoluteLineText(line, 0, 39).stripTrailing());
                }
            });
            assertThat(displayed).containsExactlyElementsOf(
                    java.util.stream.Stream.concat(
                            java.util.stream.IntStream.rangeClosed(1, 200).mapToObj(Integer::toString),
                            java.util.stream.Stream.of("tail")).toList());
        }
    }

    /**
     * Coordinates the should write terminal input to connected session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldWriteTerminalInputToConnectedSession() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        awaitWrites(coordinator);
        assertThat(connector.session.writes).containsExactly(new byte[] { 'A' });
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .bytesSent()).isEqualTo(1);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .lastSentAt()).isPresent();
    }

    private static SshConnectionParameters parameters() {
        return new SshConnectionParameters("host", 22, "user", new SshAuthentication.Password(new char[0]));
    }

    private static void awaitConnection(FakeConnector connector, TerminalSessionCoordinator coordinator) throws InterruptedException {
        assertThat(connector.connected.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(connector.session).isNotNull();
        awaitCondition(coordinator::canDisconnect);
    }

    private static void awaitWrites(TerminalSessionCoordinator coordinator) {
        assertThat(coordinator.awaitInputWritten(java.time.Duration.ofSeconds(5))).isTrue();
    }

    /**
     * Coordinates the should mark prompt idle session as command editing when user input is sent helper behavior for the surrounding workflow.
     */
    @Test
    void shouldMarkPromptIdleSessionAsCommandEditingWhenUserInputIsSent() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        connector.listener.onEvent(SshShellSessionEvent.output("\u001B]133;A\u0007\u001B]133;B\u0007".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .shellState() == SessionShellState.PROMPT_IDLE);

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.COMMAND_EDITING);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellStateProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-input"));
    }

    /**
     * Coordinates the await condition helper behavior for the surrounding workflow.
     */
    private static void awaitCondition(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
    }

    /**
     * Coordinates the should connect with last reported terminal size helper behavior for the surrounding workflow.
     */
    @Test
    void shouldConnectWithLastReportedTerminalSize() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        panel.setSize(120, 60);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(connector.initialSize).isEqualTo(panel.currentTerminalSize());
    }

    /**
     * Coordinates the should refresh terminal size before connecting helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRefreshTerminalSizeBeforeConnecting() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        panel.setSize(240, 120);
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(connector.initialSize).isEqualTo(panel.estimateTerminalSize());
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionState()).contains("CONNECTED");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionStateProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("ssh-session"));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalSize()).contains(connector.initialSize);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalSizeProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should ignore input after remote channel close helper behavior for the surrounding workflow.
     */
    @Test
    void shouldIgnoreInputAfterRemoteChannelClose() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        connector.listener.onEvent(new SshShellSessionEvent(cz.auderis.audatty.ssh.SshShellSessionEventType.CLOSED, new byte[0], ""));

        // When
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 'A');
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyTyped(event);
        }

        // Then
        awaitWrites(coordinator);
        assertThat(connector.session.writes).isEmpty();
    }

    /**
     * Coordinates the should enable reconnect for successful public key connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEnableReconnectForSuccessfulPublicKeyConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa"))));
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.canReconnect()).isTrue();
    }

    /**
     * Coordinates the should not enable reconnect for password connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNotEnableReconnectForPasswordConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.canReconnect()).isFalse();
    }

    /**
     * Coordinates the should report alternate screen status after output changes screen buffer helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReportAlternateScreenStatusAfterOutputChangesScreenBuffer() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        List<TerminalSessionStatus> statuses = new ArrayList<>();
        coordinator.setStatusConsumer(statuses::add);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output("\u001B[?1049h".getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> statuses.stream()
                                     .anyMatch(TerminalSessionStatus::alternateScreen));
        assertThat(statuses).anyMatch(TerminalSessionStatus::alternateScreen);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .alternateScreen()).contains(true);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .alternateScreenProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should aggregate terminal semantic events from output helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateTerminalSemanticEventsFromOutput() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output((
                "\u001B]7;file://host/srv/app\u0007"
                        + "\u001B]133;C\u0007").getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .currentDirectory()
                                        .isPresent());
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .currentDirectory())
                .hasValueSatisfying(currentDirectory -> assertThat(currentDirectory.path()).isEqualTo("/srv/app"));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .currentDirectory())
                .hasValueSatisfying(currentDirectory -> {
                    assertThat(currentDirectory.expectedHost()).isEqualTo("host");
                    assertThat(currentDirectory.hostMismatch()).isFalse();
                });
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.COMMAND_RUNNING);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .bytesReceived()).isGreaterThan(0);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .lastReceivedAt()).isPresent();
    }

    /**
     * Coordinates the should aggregate connection steps into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateConnectionStepsIntoSemanticSnapshot() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.connectionStep("AUTHENTICATED", "SUCCEEDED", ""));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentConnectionSteps())
                .singleElement()
                .satisfies(step -> {
                    assertThat(step.step()).isEqualTo("AUTHENTICATED");
                    assertThat(step.status()).isEqualTo("SUCCEEDED");
                    assertThat(step.source()).isEqualTo("ssh-session");
                });
    }

    /**
     * Coordinates the should track reconnect requests in connection health helper behavior for the surrounding workflow.
     */
    @Test
    void shouldTrackReconnectRequestsInConnectionHealth() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa"))));
        awaitConnection(connector, coordinator);

        // When
        coordinator.reconnect();

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .connectionHealth()
                              .reconnectCount()).isEqualTo(1);
    }

    /**
     * Coordinates the should aggregate paste activity into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregatePasteActivityIntoSemanticSnapshot() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        panel.emitPasteText("line\n");

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("PASTE");
                    assertThat(activity.attributes())
                            .containsEntry("outcome", "REVIEW");
                    assertThat(activity.attributes()
                                       .get("findings")).contains("paste.trailing-newline");
                });
    }

    /**
     * Coordinates the should aggregate terminal focus into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregateTerminalFocusIntoSemanticSnapshot() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        for (java.awt.event.FocusListener listener : panel.getFocusListeners()) {
            listener.focusGained(new java.awt.event.FocusEvent(panel, java.awt.event.FocusEvent.FOCUS_GAINED));
        }

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalFocused()).contains(true);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .terminalFocusProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should record special key mode into semantic snapshot helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordSpecialKeyModeIntoSemanticSnapshot() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.recordSpecialKeyMode(panel.specialKeysSentToServer());

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .specialKeysSentToServer())
                .contains(panel.specialKeysSentToServer());
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .specialKeyModeProvenance())
                .hasValueSatisfying(provenance -> assertThat(provenance.source()).isEqualTo("terminal-panel"));
    }

    /**
     * Coordinates the should replay input sequence through paste inspection and record activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReplayInputSequenceThroughPasteInspectionAndRecordActivity() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        boolean replayed = coordinator.replayInputSequence("first\r\nsecond");

        // Then
        assertThat(replayed).isTrue();
        awaitWrites(coordinator);
        assertThat(connector.session.writes).containsExactly("first\r\nsecond".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .extracting(activity -> activity.type()
                                                .name())
                .containsExactly("PASTE", "INPUT_SEQUENCE_REPLAY");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .get(1)
                              .attributes())
                .containsEntry("characters", "13")
                .containsEntry("lines", "2")
                .doesNotContainValue("first\r\nsecond");
    }

    /**
     * Coordinates the should send sensitive text through redacted path helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            true,  true
            false, false
            """)
    void shouldSendSensitiveTextThroughRedactedPath(boolean connected, boolean expectedEmitted) throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        if (connected) {
            coordinator.connect(parameters());
            awaitConnection(connector, coordinator);
        }

        // When
        boolean emitted = coordinator.sendSensitiveText("secret\n".toCharArray());

        // Then
        assertThat(emitted).isEqualTo(expectedEmitted);
        if (connected) {
            awaitWrites(coordinator);
            assertThat(connector.session.writes).containsExactly("secret\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThat(coordinator.rawCommunicationCapture().snapshot()).singleElement()
                    .satisfies(packet -> assertThat(new String(packet.bytes(), StandardCharsets.US_ASCII))
                            .contains("redacted", "7 byte")
                            .doesNotContain("secret"));
            assertThat(coordinator.semanticStateSource()
                                  .snapshot()
                                  .recentLocalActivities())
                    .singleElement()
                    .satisfies(activity -> {
                        assertThat(activity.type()
                                           .name()).isEqualTo("SENSITIVE_INPUT");
                        assertThat(activity.source()).isEqualTo("sensitive-input");
                        assertThat(activity.attributes())
                                .containsEntry("characters", "7")
                                .containsEntry("lines", "2")
                                .containsEntry("encodedBytes", "7")
                                .doesNotContainValue("secret\n");
                    });
        } else {
            assertThat(coordinator.semanticStateSource()
                                  .snapshot()
                                  .recentLocalActivities()).isEmpty();
        }
    }

    /**
     * Coordinates the should aggregate port forwarding activity after connection helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAggregatePortForwardingActivityAfterConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        SshConnectionParameters parameters = new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.Password(new char[0]),
                null,
                null,
                List.of(
                        new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80),
                        new SshPortForwardingRule("db", SshPortForwardingKind.REMOTE, true, "127.0.0.1", 15432, "target", 5432),
                        new SshPortForwardingRule("disabled", SshPortForwardingKind.DYNAMIC, false, "127.0.0.1", 1080, "", 0)));

        // When
        coordinator.connect(parameters);
        awaitConnection(connector, coordinator);

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("PORT_FORWARDING");
                    assertThat(activity.attributes())
                            .containsEntry("enabledRules", "2")
                            .containsEntry("localRules", "1")
                            .containsEntry("remoteRules", "1")
                            .containsEntry("dynamicRules", "0")
                            .containsEntry("failedRules", "0");
                    assertThat(activity.attributes()).doesNotContainValue("target");
                });
    }

    /**
     * Coordinates the should record redacted sftp transfer activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordRedactedSftpTransferActivity() {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);

        // When
        coordinator.recordSftpTransferActivity(new SftpTransferActivity("DOWNLOAD", "COMPLETED", true, 1024, 2048));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()
                                       .name()).isEqualTo("SFTP_TRANSFER");
                    assertThat(activity.source()).isEqualTo("sftp-transfer");
                    assertThat(activity.attributes())
                            .containsEntry("direction", "DOWNLOAD")
                            .containsEntry("status", "COMPLETED")
                            .containsEntry("overwrite", "true")
                            .containsEntry("transferredBytes", "1024")
                            .containsEntry("totalBytes", "2048");
                    assertThat(activity.attributes()).doesNotContainValue("/srv/secret.txt");
                });
    }

    /**
     * Coordinates the should record policy decisions for clipboard and hyperlink events helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordPolicyDecisionsForClipboardAndHyperlinkEvents() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.recordIdentity(new SessionIdentity(
                "session-1",
                "profile-1",
                "prod",
                "host",
                22,
                "user"));
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        connector.listener.onEvent(SshShellSessionEvent.output((
                "\u001B]52;c;c2VjcmV0\u0007"
                        + "\u001B]8;id=issue;https://example.test\u001B\\link\u001B]8;;\u001B\\").getBytes(java.nio.charset.StandardCharsets.UTF_8)));

        // Then
        awaitCondition(() -> coordinator.semanticStateSource()
                                        .snapshot()
                                        .recentLocalActivities()
                                        .size() >= 4);
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .extracting(activity -> activity.type()
                                                .name())
                .containsExactly("POLICY_DECISION", "POLICY_DECISION", "POLICY_DECISION", "POLICY_DECISION");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .getFirst()
                              .attributes())
                .containsEntry("feature", "clipboard")
                .containsEntry("outcome", "ALLOW")
                .containsEntry("sessionId", "session-1")
                .containsEntry("savedServerId", "profile-1")
                .containsEntry("connectionState", "CONNECTED")
                .containsEntry("shellState", "UNKNOWN")
                .containsEntry("encodedBytes", "8")
                .doesNotContainValue("c2VjcmV0");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .get(1)
                              .attributes())
                .containsEntry("feature", "clipboard")
                .containsEntry("outcome", "DENY")
                .containsEntry("characters", "6")
                .doesNotContainValue("secret")
                .doesNotContainValue("c2VjcmV0");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities()
                              .get(2)
                              .attributes())
                .containsEntry("feature", "hyperlink")
                .containsEntry("outcome", "IGNORE")
                .containsEntry("active", "true")
                .doesNotContainValue("https://example.test");
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentTerminalEvents()
                              .getFirst()
                              .attributes())
                .doesNotContainValue("c2VjcmV0")
                .doesNotContainValue("secret");
    }

    /**
     * Coordinates the should record redacted hyperlink activation activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecordRedactedHyperlinkActivationActivity() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, new FakeConnector());

        // When
        coordinator.recordHyperlinkActivation(
                "ALLOW",
                "hyperlink.opened",
                new TerminalHyperlinkActivation("https://example.test/secret", "ticket", 2, 1));

        // Then
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .singleElement()
                .satisfies(activity -> {
                    assertThat(activity.type()).isEqualTo(cz.auderis.audatty.app.semantic.SessionLocalActivityType.POLICY_DECISION);
                    assertThat(activity.source()).isEqualTo("hyperlink-activation");
                    assertThat(activity.attributes()).containsEntry("scheme", "https");
                    assertThat(activity.attributes()).containsEntry("outcome", "ALLOW");
                    assertThat(activity.attributes()).doesNotContainValue("https://example.test/secret");
                });
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> reconnectableParameterCases() {
        SshPortForwardingRule rule = new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80);
        cz.auderis.audatty.ssh.SshAntiIdlePolicy antiIdle = new cz.auderis.audatty.ssh.SshAntiIdlePolicy(
                true,
                java.time.Duration.ofSeconds(60),
                " ");
        cz.auderis.audatty.ssh.SshKeepalivePolicy keepalive = new cz.auderis.audatty.ssh.SshKeepalivePolicy(true, java.time.Duration.ofSeconds(30));
        return java.util.stream.Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(
                        new SshAuthentication.PublicKeyFile(java.nio.file.Path.of("id_rsa")), antiIdle, keepalive, List.of(rule), true),
                org.junit.jupiter.params.provider.Arguments.of(
                        new SshAuthentication.Password(new char[] { 'x' }), antiIdle, keepalive, List.of(rule), false));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("reconnectableParameterCases")
    void shouldKeepSessionPoliciesInReconnectableParameters(
            SshAuthentication authentication,
            cz.auderis.audatty.ssh.SshAntiIdlePolicy antiIdle,
            cz.auderis.audatty.ssh.SshKeepalivePolicy keepalive,
            List<SshPortForwardingRule> rules,
            boolean expectedReconnectable
    ) {
        // Given
        SshConnectionParameters parameters = new SshConnectionParameters("host", 22, "user", authentication, antiIdle, keepalive, rules);

        // When
        SshConnectionParameters reconnectable = TerminalSessionCoordinator.reconnectableParameters(parameters);

        // Then
        if (expectedReconnectable) {
            assertThat(reconnectable).isEqualTo(parameters);
        } else {
            assertThat(reconnectable).isNull();
        }
    }

    @Test
    void shouldSendTerminalRepliesWithoutMarkingCommandEditing() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        panel.acceptOutput("\u001B]133;A\u0007\u001B]133;B\u0007".getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // When
        panel.acceptOutput("\u001B[6n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        awaitWrites(coordinator);

        // Then
        assertThat(connector.session.writes).containsExactly("\u001B[1;1R".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .shellState()).isEqualTo(SessionShellState.PROMPT_IDLE);
    }

    @Test
    void shouldWriteInputOffTheCallingThreadInOrder() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);

        // When
        for (char character : "abc".toCharArray()) {
            coordinator.sendMcpText(Character.toString(character));
        }
        awaitWrites(coordinator);

        // Then
        assertThat(connector.session.writes).containsExactly(new byte[] { 'a' }, new byte[] { 'b' }, new byte[] { 'c' });
        assertThat(connector.session.writerThreads)
                .allSatisfy(name -> assertThat(name).startsWith("audatty-ssh-writer-"));
    }

    @Test
    void shouldCloseSessionAndRejectFurtherConnectsWhenClosed() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        coordinator.connect(parameters());
        awaitConnection(connector, coordinator);
        FakeSession firstSession = connector.session;

        // When
        coordinator.close();
        awaitCondition(() -> firstSession.closed);
        coordinator.connect(parameters());

        // Then
        assertThat(coordinator.isClosed()).isTrue();
        assertThat(firstSession.closed).isTrue();
        assertThat(connector.connectCount).isEqualTo(1);
        assertThat(coordinator.sendMcpText("x")).isFalse();
    }

    @Test
    void shouldReportFailedForwardingRuleWithoutFailingConnection() throws InterruptedException {
        // Given
        FakeConnector connector = new FakeConnector();
        connector.failingForwardingRule = "broken";
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(panel, connector);
        List<UserDiagnostic> diagnostics = java.util.Collections.synchronizedList(new ArrayList<>());
        coordinator.setDiagnosticConsumer(diagnostics::add);
        SshConnectionParameters parameters = new SshConnectionParameters(
                "host",
                22,
                "user",
                new SshAuthentication.Password(new char[0]),
                null,
                null,
                List.of(
                        new SshPortForwardingRule("web", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80),
                        new SshPortForwardingRule("broken", SshPortForwardingKind.LOCAL, true, "127.0.0.1", 8081, "target", 81)));

        // When
        coordinator.connect(parameters);
        awaitConnection(connector, coordinator);
        awaitCondition(() -> !diagnostics.isEmpty());

        // Then
        assertThat(coordinator.canDisconnect()).isTrue();
        assertThat(diagnostics).singleElement()
                               .satisfies(diagnostic -> {
                                   assertThat(diagnostic.title()).isEqualTo("Port Forwarding Failure");
                                   assertThat(diagnostic.message()).contains("broken")
                                                                   .contains("BindException")
                                                                   .doesNotContain("target");
                               });
        assertThat(coordinator.semanticStateSource()
                              .snapshot()
                              .recentLocalActivities())
                .filteredOn(activity -> activity.type()
                                                .name()
                                                .equals("PORT_FORWARDING"))
                .singleElement()
                .satisfies(activity -> assertThat(activity.attributes()).containsEntry("failedRules", "1"));
    }

    /**
     * Provides fake connector behavior for desktop application code.
     */
    private static final class FakeConnector implements SshShellSessionConnector {
        private final CountDownLatch connected = new CountDownLatch(1);
        private FakeSession session;
        private TerminalSize initialSize;
        private SshShellSessionListener listener;
        private String failingForwardingRule;
        private volatile int connectCount;

        @Override
        public SshShellSession connect(
                SshConnectionParameters parameters,
                TerminalSize initialSize,
                SshShellSessionListener listener
        ) {
            this.initialSize = initialSize;
            this.listener = listener;
            connectCount++;
            session = new FakeSession();
            if (failingForwardingRule != null) {
                listener.onEvent(SshShellSessionEvent.portForwardingFailed(failingForwardingRule, new java.net.BindException("in use")));
            }
            listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
            connected.countDown();
            return session;
        }
    }

    /**
     * Provides fake session behavior for desktop application code.
     */
    private static final class FakeSession implements SshShellSession {
        private final List<byte[]> writes = java.util.Collections.synchronizedList(new ArrayList<>());
        private final List<String> writerThreads = java.util.Collections.synchronizedList(new ArrayList<>());
        private volatile boolean closed;

        /**
         * {@inheritDoc}
         */
        @Override
        public SshConnectionState state() {
            return SshConnectionState.CONNECTED;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void write(byte[] bytes) {
            writes.add(bytes.clone());
            writerThreads.add(Thread.currentThread()
                                    .getName());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void resize(TerminalSize size) {
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
