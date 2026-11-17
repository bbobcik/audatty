package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.app.policy.SessionPolicyContext;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default session semantic model test behavior for semantic session code.
 */

class DefaultSessionSemanticModelTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            A,,  PROMPT_RENDERING, MEDIUM
            B,,  PROMPT_IDLE,      LOW
            C,,  COMMAND_RUNNING,  MEDIUM
            D,3, COMMAND_FINISHED, LOW
            X,,  UNKNOWN,          LOW
            """)
    void shouldUpdateShellStateFromOsc133Markers(
            String marker,
            String parameters,
            SessionShellState expectedState,
            SemanticObservationConfidence expectedConfidence
    ) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, marker, parameters));

        // Then
        SessionSemanticSnapshot snapshot = model.snapshot();
        assertThat(snapshot.shellState()).isEqualTo(expectedState);
        assertThat(snapshot.shellStateProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("OSC133");
            assertThat(provenance.confidence()).isEqualTo(expectedConfidence);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
        if ("D".equals(marker)) {
            assertThat(snapshot.lastExitStatus()).contains(3);
            assertThat(snapshot.lastExitStatusProvenance()).hasValueSatisfying(provenance -> {
                assertThat(provenance.source()).isEqualTo("OSC133");
                assertThat(provenance.confidence()).isEqualTo(expectedConfidence);
                assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
            });
        }
    }

    private static DefaultSessionSemanticModel model() {
        return new DefaultSessionSemanticModel(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC),
                10);
    }

    /**
     * Coordinates the should keep medium confidence for ordered osc133 markers helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            A, PROMPT_RENDERING
            B, PROMPT_IDLE
            C, COMMAND_RUNNING
            D, COMMAND_FINISHED
            """)
    void shouldKeepMediumConfidenceForOrderedOsc133Markers(String finalMarker, SessionShellState expectedState) {
        // Given
        DefaultSessionSemanticModel model = model();
        for (String marker : List.of("A", "B", "C", "D")) {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, marker, "D".equals(marker) ? "0" : ""));
            if (marker.equals(finalMarker)) {
                break;
            }
        }

        // Then
        assertThat(model.snapshot()
                        .shellState()).isEqualTo(expectedState);
        assertThat(model.snapshot()
                        .shellStateProvenance()).hasValueSatisfying(provenance ->
                assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.MEDIUM));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            1,  COMMAND_EDITING, terminal-input, MEDIUM
            8,  COMMAND_EDITING, terminal-input, MEDIUM
            0,  PROMPT_IDLE,     OSC133,         MEDIUM
            -1, PROMPT_IDLE,     OSC133,         MEDIUM
            """)
    void shouldMoveFromPromptIdleToCommandEditingWhenUserInputIsSent(
            int byteCount,
            SessionShellState expectedState,
            String expectedSource,
            SemanticObservationConfidence expectedConfidence
    ) {
        // Given
        DefaultSessionSemanticModel model = model();
        model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, "A", ""));
        model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, "B", ""));

        // When
        model.recordTerminalInput(byteCount);

        // Then
        assertThat(model.snapshot()
                        .shellState()).isEqualTo(expectedState);
        assertThat(model.snapshot()
                        .shellStateProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo(expectedSource);
            assertThat(provenance.confidence()).isEqualTo(expectedConfidence);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should record bounded command transcript from osc133 markers helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            0,  false
            17, true
            """)
    void shouldRecordBoundedCommandTranscriptFromOsc133Markers(int exitStatus, boolean expectedFailed) {
        // Given
        DefaultSessionSemanticModel model = model();
        model.setRemoteHost("prod.example.test");
        model.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(
                25,
                "file://prod.example.test/srv/app",
                "prod.example.test",
                "/srv/app"));
        model.recordBytesReceived(120);

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "C", ""));
        model.recordBytesReceived(42);
        model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "D", Integer.toString(exitStatus)));

        // Then
        assertThat(model.snapshot()
                        .recentCommandTranscript())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.sequence()).isEqualTo(1);
                    assertThat(entry.remoteHost()).isEqualTo("prod.example.test");
                    assertThat(entry.currentDirectory()).isEqualTo("/srv/app");
                    assertThat(entry.complete()).isTrue();
                    assertThat(entry.exitStatus()).isEqualTo(exitStatus);
                    assertThat(entry.failed()).isEqualTo(expectedFailed);
                    assertThat(entry.outputStartBytes()).isEqualTo(120);
                    assertThat(entry.outputEndBytes()).isEqualTo(162);
                    assertThat(entry.outputBytes()).isEqualTo(42);
                    assertThat(entry.provenance()
                                    .source()).isEqualTo("OSC133");
                    assertThat(entry.provenance()
                                    .confidence()).isEqualTo(SemanticObservationConfidence.MEDIUM);
                });
    }

    /**
     * Coordinates the should keep low confidence transcript entries for broken osc133 command boundaries helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            D, false
            C, false
            """)
    void shouldKeepLowConfidenceTranscriptEntriesForBrokenOsc133CommandBoundaries(String marker, boolean complete) {
        // Given
        DefaultSessionSemanticModel model = model();
        model.recordBytesReceived(64);

        // When
        if ("D".equals(marker)) {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "D", "1"));
        } else {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "C", ""));
            model.recordBytesReceived(8);
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "C", ""));
        }

        // Then
        assertThat(model.snapshot()
                        .recentCommandTranscript())
                .singleElement()
                .satisfies(entry -> {
                    assertThat(entry.complete()).isEqualTo(complete);
                    assertThat(entry.provenance()
                                    .confidence()).isEqualTo(SemanticObservationConfidence.LOW);
                });
    }

    /**
     * Coordinates the should track runtime selection and activity with app provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "true", "false" })
    void shouldTrackRuntimeSelectionAndActivityWithAppProvenance(boolean selected) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordSessionStarted(selected);

        // Then
        assertThat(model.snapshot()
                        .sessionStartedAt()).contains(Instant.parse("2026-05-29T12:00:00Z"));
        assertThat(model.snapshot()
                        .selected()).contains(selected);
        assertThat(model.snapshot()
                        .lastActivityAt()).contains(Instant.parse("2026-05-29T12:00:00Z"));
        assertThat(model.snapshot()
                        .runtimeProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("app-session");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should update current directory from osc7 helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            file://prod.example/srv/app, prod.example, /srv/app
            file:///home/user,         '',           /home/user
            """)
    void shouldUpdateCurrentDirectoryFromOsc7(String uri, String host, String path) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(12, uri, host, path));

        // Then
        assertThat(model.snapshot()
                        .currentDirectory()).hasValueSatisfying(currentDirectory -> {
            assertThat(currentDirectory.uri()).isEqualTo(uri);
            assertThat(currentDirectory.host()).isEqualTo(host);
            assertThat(currentDirectory.path()).isEqualTo(path);
            assertThat(currentDirectory.expectedHost()).isEmpty();
            assertThat(currentDirectory.hostMismatch()).isFalse();
            assertThat(currentDirectory.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
            assertThat(currentDirectory.provenance()
                                       .source()).isEqualTo("OSC7");
            assertThat(currentDirectory.provenance()
                                       .confidence()).isEqualTo(SemanticObservationConfidence.MEDIUM);
            assertThat(currentDirectory.provenance()
                                       .observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should compare osc7 host with remote host helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            prod.example, prod.example, false
            other.example, prod.example, true
            '',           prod.example, false
            prod.example, '',           false
            """)
    void shouldCompareOsc7HostWithRemoteHost(String announcedHost, String remoteHost, boolean expectedMismatch) {
        // Given
        DefaultSessionSemanticModel model = model();
        model.setRemoteHost(remoteHost);

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(
                12,
                "file://" + announcedHost + "/srv/app",
                announcedHost,
                "/srv/app"));

        // Then
        assertThat(model.snapshot()
                        .currentDirectory()).hasValueSatisfying(currentDirectory -> {
            assertThat(currentDirectory.host()).isEqualTo(announcedHost);
            assertThat(currentDirectory.expectedHost()).isEqualTo(remoteHost);
            assertThat(currentDirectory.hostMismatch()).isEqualTo(expectedMismatch);
        });
    }

    /**
     * Coordinates the should expose semantic discrepancies helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            host-mismatch,  CURRENT_DIRECTORY_HOST_MISMATCH
            shell-marker,   LOW_CONFIDENCE_SHELL_STATE
            exit-status,    LOW_CONFIDENCE_EXIT_STATUS
            """)
    void shouldExposeSemanticDiscrepancies(String trigger, String expectedType) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        if ("host-mismatch".equals(trigger)) {
            model.setRemoteHost("prod.example.test");
            model.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(
                    12,
                    "file://other.example.test/srv/app",
                    "other.example.test",
                    "/srv/app"));
        } else if ("shell-marker".equals(trigger)) {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, "B", ""));
        } else {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(6, "D", "17"));
        }

        // Then
        assertThat(model.snapshot()
                        .discrepancies())
                .anySatisfy(discrepancy -> {
                    assertThat(discrepancy.type()).isEqualTo(expectedType);
                    assertThat(discrepancy.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
                });
    }

    /**
     * Coordinates the should keep bounded recent event history helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "2,3", "1,2" })
    void shouldKeepBoundedRecentEventHistory(int limit, int eventCount) {
        // Given
        DefaultSessionSemanticModel model = new DefaultSessionSemanticModel(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC),
                limit);

        // When
        for (int index = 0; index < eventCount; index++) {
            model.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(1, "A", Integer.toString(index)));
        }

        // Then
        assertThat(model.snapshot()
                        .recentTerminalEvents()).hasSize(limit);
    }

    /**
     * Coordinates the should track terminal size with local provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "80,24", "132,43" })
    void shouldTrackTerminalSizeWithLocalProvenance(int columns, int rows) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordTerminalSize(new TerminalSize(columns, rows));

        // Then
        assertThat(model.snapshot()
                        .terminalSize()).contains(new TerminalSize(columns, rows));
        assertThat(model.snapshot()
                        .terminalSizeProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("terminal-panel");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            session-1, profile-1, Prod, prod.example.test, 22, ops
            session-2, '',        Dev,  dev.example.test,  2222, dev
            """)
    void shouldTrackSessionIdentityWithProfileProvenance(
            String sessionId,
            String savedServerId,
            String title,
            String remoteHost,
            int remotePort,
            String username
    ) {
        // Given
        DefaultSessionSemanticModel model = model();
        SessionIdentity identity = new SessionIdentity(sessionId, savedServerId, title, remoteHost, remotePort, username);

        // When
        model.recordIdentity(identity);

        // Then
        assertThat(model.snapshot()
                        .identity()).contains(identity);
        assertThat(model.snapshot()
                        .identityProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("saved-profile");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should track terminal focus with local provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "true", "false" })
    void shouldTrackTerminalFocusWithLocalProvenance(boolean focused) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordTerminalFocus(focused);

        // Then
        assertThat(model.snapshot()
                        .terminalFocused()).contains(focused);
        assertThat(model.snapshot()
                        .terminalFocusProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("terminal-panel");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should track terminal runtime modes with local provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            alternate-screen, true
            alternate-screen, false
            special-key-mode, true
            special-key-mode, false
            """)
    void shouldTrackTerminalRuntimeModesWithLocalProvenance(String mode, boolean enabled) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        if ("alternate-screen".equals(mode)) {
            model.recordAlternateScreen(enabled);
        } else {
            model.recordSpecialKeyMode(enabled);
        }

        // Then
        SessionSemanticSnapshot snapshot = model.snapshot();
        if ("alternate-screen".equals(mode)) {
            assertThat(snapshot.alternateScreen()).contains(enabled);
            assertThat(snapshot.alternateScreenProvenance()).hasValueSatisfying(provenance -> {
                assertThat(provenance.source()).isEqualTo("terminal-panel");
                assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
                assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
            });
        } else {
            assertThat(snapshot.specialKeysSentToServer()).contains(enabled);
            assertThat(snapshot.specialKeyModeProvenance()).hasValueSatisfying(provenance -> {
                assertThat(provenance.source()).isEqualTo("terminal-panel");
                assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
                assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
            });
        }
    }

    /**
     * Coordinates the should track connection state with ssh provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "CONNECTING", "CONNECTED", "FAILED" })
    void shouldTrackConnectionStateWithSshProvenance(String connectionState) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordConnectionState(connectionState);

        // Then
        assertThat(model.snapshot()
                        .connectionState()).contains(connectionState);
        assertThat(model.snapshot()
                        .connectionStateProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("ssh-session");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should track connection steps helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            AUTHENTICATED, SUCCEEDED
            CONNECT,       FAILED
            """)
    void shouldTrackConnectionSteps(String step, String status) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordConnectionStep(step, status, "ssh-session", "detail");

        // Then
        assertThat(model.snapshot()
                        .recentConnectionSteps())
                .singleElement()
                .satisfies(connectionStep -> {
                    assertThat(connectionStep.step()).isEqualTo(step);
                    assertThat(connectionStep.status()).isEqualTo(status);
                    assertThat(connectionStep.source()).isEqualTo("ssh-session");
                    assertThat(connectionStep.detail()).isEqualTo("detail");
                    assertThat(connectionStep.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
                });
    }

    /**
     * Coordinates the should track connection byte counters helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            received, 12, 0
            sent,     0, 7
            """)
    void shouldTrackConnectionByteCounters(String direction, long expectedReceived, long expectedSent) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        if ("received".equals(direction)) {
            model.recordBytesReceived((int) expectedReceived);
        } else {
            model.recordBytesSent((int) expectedSent);
        }

        // Then
        assertThat(model.snapshot()
                        .connectionHealth()
                        .bytesReceived()).isEqualTo(expectedReceived);
        assertThat(model.snapshot()
                        .connectionHealth()
                        .bytesSent()).isEqualTo(expectedSent);
        if ("received".equals(direction)) {
            assertThat(model.snapshot()
                            .connectionHealth()
                            .lastReceivedAt()).contains(Instant.parse("2026-05-29T12:00:00Z"));
            assertThat(model.snapshot()
                            .connectionHealth()
                            .lastSentAt()).isEmpty();
        } else {
            assertThat(model.snapshot()
                            .connectionHealth()
                            .lastSentAt()).contains(Instant.parse("2026-05-29T12:00:00Z"));
            assertThat(model.snapshot()
                            .connectionHealth()
                            .lastReceivedAt()).isEmpty();
        }
    }

    /**
     * Coordinates the should track reconnect count helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "1", "2" })
    void shouldTrackReconnectCount(int reconnects) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        for (int index = 0; index < reconnects; index++) {
            model.recordReconnectRequested();
        }

        // Then
        assertThat(model.snapshot()
                        .connectionHealth()
                        .reconnectCount()).isEqualTo(reconnects);
    }

    /**
     * Coordinates the should track parser plugin with profile provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "vt-xterm", "custom-parser" })
    void shouldTrackParserPluginWithProfileProvenance(String parserPluginId) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordParserPlugin(parserPluginId);

        // Then
        assertThat(model.snapshot()
                        .parserPluginId()).contains(parserPluginId);
        assertThat(model.snapshot()
                        .parserPluginProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("saved-profile");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should track advertised terminal identity with ssh provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            xterm-256color, COLORTERM
            vt100,          ''
            """)
    void shouldTrackAdvertisedTerminalIdentityWithSshProvenance(String term, String environmentName) {
        // Given
        DefaultSessionSemanticModel model = model();
        List<String> environmentNames = environmentName.isBlank() ? List.of() : List.of(environmentName);

        // When
        model.recordTerminalIdentity(term, environmentNames);

        // Then
        assertThat(model.snapshot()
                        .terminalIdentity()).hasValueSatisfying(identity -> {
            assertThat(identity.term()).isEqualTo(term);
            assertThat(identity.environmentVariableNames()).containsExactlyElementsOf(environmentNames);
            assertThat(identity.provenance()
                               .source()).isEqualTo("ssh-terminal-identity");
            assertThat(identity.provenance()
                               .confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(identity.provenance()
                               .observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should track feature policy with profile provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "CONFIRM_MULTILINE", "REJECT_MULTILINE" })
    void shouldTrackFeaturePolicyWithProfileProvenance(String pastePolicy) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.recordFeaturePolicy(SessionFeaturePolicyState.conservative(pastePolicy));

        // Then
        assertThat(model.snapshot()
                        .featurePolicy()).hasValueSatisfying(featurePolicy -> {
            assertThat(featurePolicy.pastePolicy()).isEqualTo(pastePolicy);
            assertThat(featurePolicy.remoteClipboardPolicy()).isEqualTo("ASK");
            assertThat(featurePolicy.hyperlinkPolicy()).isEqualTo("IGNORE");
            assertThat(featurePolicy.inlineGraphicsPolicy()).isEqualTo("DISABLED");
        });
        assertThat(model.snapshot()
                        .featurePolicyProvenance()).hasValueSatisfying(provenance -> {
            assertThat(provenance.source()).isEqualTo("saved-profile");
            assertThat(provenance.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
            assertThat(provenance.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
        });
    }

    /**
     * Coordinates the should keep bounded recent local activity history helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "2,3", "1,2" })
    void shouldKeepBoundedRecentLocalActivityHistory(int limit, int activityCount) {
        // Given
        DefaultSessionSemanticModel model = new DefaultSessionSemanticModel(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC),
                limit);

        // When
        for (int index = 0; index < activityCount; index++) {
            model.recordLocalActivity(SessionLocalActivityType.PASTE, "test", Map.of("index", Integer.toString(index)));
        }

        // Then
        assertThat(model.snapshot()
                        .recentLocalActivities()).hasSize(limit);
    }

    /**
     * Coordinates the should keep bounded recent heuristic observation history helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "2,3", "1,2" })
    void shouldKeepBoundedRecentHeuristicObservationHistory(int limit, int observationCount) {
        // Given
        DefaultSessionSemanticModel model = new DefaultSessionSemanticModel(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC),
                limit);

        // When
        for (int index = 0; index < observationCount; index++) {
            model.recordHeuristicObservations(List.of(new SemanticObservation(
                    "shell.prompt",
                    "idle",
                    "test-heuristic",
                    SemanticObservationConfidence.MEDIUM,
                    Instant.parse("2026-05-29T12:00:00Z"),
                    Map.of("index", Integer.toString(index)))));
        }

        // Then
        assertThat(model.snapshot()
                        .recentHeuristicObservations()).hasSize(limit);
        assertThat(model.snapshot()
                        .lastActivityAt()).contains(Instant.parse("2026-05-29T12:00:00Z"));
    }

    /**
     * Coordinates the should track completed hyperlink ranges with osc8 provenance helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            https://example.test/ticket, issue-1, https
            ssh://host.example,         '',      ssh
            """)
    void shouldTrackCompletedHyperlinkRangesWithOsc8Provenance(String uri, String id, String scheme) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.hyperlink(20, uri, id, true, 2, 3));
        model.acceptTerminalEvent(TerminalSemanticEvent.hyperlink(8, "", "", false, 7, 3));

        // Then
        assertThat(model.snapshot()
                        .recentHyperlinkRanges())
                .singleElement()
                .satisfies(range -> {
                    assertThat(range.uri()).isEqualTo(uri);
                    assertThat(range.id()).isEqualTo(id);
                    assertThat(range.startColumn()).isEqualTo(2);
                    assertThat(range.startRow()).isEqualTo(3);
                    assertThat(range.endColumn()).isEqualTo(7);
                    assertThat(range.endRow()).isEqualTo(3);
                    assertThat(range.uriScheme()).isEqualTo(scheme);
                    assertThat(range.provenance()
                                    .source()).isEqualTo("OSC8");
                    assertThat(range.provenance()
                                    .confidence()).isEqualTo(SemanticObservationConfidence.MEDIUM);
                    assertThat(range.observedAt()).isEqualTo(Instant.parse("2026-05-29T12:00:00Z"));
                });
    }

    /**
     * Coordinates the should expose redacted session policy context helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            CONNECTED, true
            DISCONNECTED, false
            """)
    void shouldExposeRedactedSessionPolicyContext(String connectionState, boolean selected) {
        // Given
        DefaultSessionSemanticModel model = model();
        model.recordIdentity(new SessionIdentity("session-1", "profile-1", "prod", "prod.example.test", 22, "ops"));
        model.recordConnectionState(connectionState);
        model.recordSelected(selected);
        model.recordAlternateScreen(true);
        model.recordSpecialKeyMode(false);
        model.recordFeaturePolicy(SessionFeaturePolicyState.conservative("CONFIRM_MULTILINE"));
        model.recordLocalActivity(SessionLocalActivityType.PASTE, "test", Map.of("outcome", "ALLOW"));
        model.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "test", Map.of());
        model.recordLocalActivity(SessionLocalActivityType.PASTE, "test", Map.of());
        var observation = new SemanticObservation(
                "shell.prompt",
                "idle",
                "test-heuristic",
                SemanticObservationConfidence.MEDIUM,
                Instant.parse("2026-05-29T12:00:00Z"),
                Map.of("evidence", "redacted"));
        var secondObservation = new SemanticObservation(
                "shell.command", "running", "test-heuristic", SemanticObservationConfidence.MEDIUM,
                Instant.parse("2026-05-29T12:00:00Z"), Map.of());
        model.recordHeuristicObservations(List.of(observation, secondObservation, observation));

        // When
        var policyContext = SessionPolicyContext.from(model.snapshot());

        // Then
        assertThat(policyContext.sessionId()).contains("session-1");
        assertThat(policyContext.savedServerId()).contains("profile-1");
        assertThat(policyContext.connectionState()).contains(connectionState);
        assertThat(policyContext.selected()).contains(selected);
        assertThat(policyContext.alternateScreen()).contains(true);
        assertThat(policyContext.specialKeysSentToServer()).contains(false);
        assertThat(policyContext.featurePolicy()).contains(SessionFeaturePolicyState.conservative("CONFIRM_MULTILINE"));
        assertThat(policyContext.recentLocalActivityTypes()).containsExactly("PASTE", "POLICY_DECISION");
        assertThat(policyContext.recentHeuristicObservationKinds()).containsExactly("shell.prompt", "shell.command");
        assertThat(policyContext.toString()).doesNotContain("redacted");
    }

    @ParameterizedTest
    @EnumSource(SessionLocalActivityType.class)
    void mapsHostMismatchAndDistinctLocalActivityKinds(SessionLocalActivityType activityType) {
        DefaultSessionSemanticModel model = model();
        model.setRemoteHost("prod.example.test");
        model.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(
                12, "file://other.example.test/srv/app", "other.example.test", "/srv/app"));
        model.recordLocalActivity(activityType, "test", Map.of());
        model.recordLocalActivity(activityType, "test", Map.of());

        var context = SessionPolicyContext.from(model.snapshot());

        assertThat(context.currentDirectoryHostMismatch()).isTrue();
        assertThat(context.recentLocalActivityTypes()).containsExactly(activityType.name());
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            focus-reporting,      true,  true,  false, false, NONE
            bracketed-paste,      true,  false, true,  false, NONE
            synchronized-output,  true,  false, false, true,  NONE
            mouse-normal,         true,  false, false, false, NORMAL
            mouse-button-event,   true,  false, false, false, BUTTON_EVENT
            mouse-any-event,      true,  false, false, false, ANY_EVENT
            mouse-any-event,      false, false, false, false, NONE
            """)
    void shouldTrackTerminalFeatureModeState(
            String mode,
            boolean enabled,
            boolean focusReporting,
            boolean bracketedPaste,
            boolean synchronizedOutput,
            String mouseMode
    ) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.terminalModeChanged(mode, enabled));

        // Then
        assertThat(model.snapshot()
                        .terminalFeatures()).satisfies(terminalFeatures -> {
            assertThat(terminalFeatures.focusReporting()).isEqualTo(focusReporting);
            assertThat(terminalFeatures.bracketedPaste()).isEqualTo(bracketedPaste);
            assertThat(terminalFeatures.synchronizedOutput()).isEqualTo(synchronizedOutput);
            assertThat(terminalFeatures.mouseMode()).isEqualTo(mouseMode);
        });
    }

    /**
     * Coordinates the should track terminal cursor shape state helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "BAR", "UNDERLINE", "STEADY_BLOCK" })
    void shouldTrackTerminalCursorShapeState(String cursorShape) {
        // Given
        DefaultSessionSemanticModel model = model();

        // When
        model.acceptTerminalEvent(TerminalSemanticEvent.cursorShapeChanged(cursorShape));

        // Then
        assertThat(model.snapshot()
                        .terminalFeatures()
                        .cursorShape()).isEqualTo(cursorShape);
    }

}
