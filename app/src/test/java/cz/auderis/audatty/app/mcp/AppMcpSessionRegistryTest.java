package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.app.semantic.SemanticObservation;
import cz.auderis.audatty.app.semantic.SemanticObservationConfidence;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides app mcp session registry test behavior for desktop application code.
 */

class AppMcpSessionRegistryTest {

    /**
     * Coordinates the should expose only sessions whose profile allows mcp access helper behavior for the surrounding workflow.
     */
    @Test
    void shouldExposeOnlySessionsWhoseProfileAllowsMcpAccess() {
        // Given
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(Clock.fixed(Instant.parse("2026-05-28T12:00:00Z"), ZoneOffset.UTC));
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.READ_ONLY);
        registry.register("visible", "profile-1", "prod", "prod.example.test", 22, "ops");
        registry.register("hidden", "profile-2", "dev", "dev.example.test", 22, "dev");

        // When
        registry.updateStatus("visible", SshConnectionState.CONNECTED, true, true);
        registry.select("visible");

        // Then
        assertThat(registry.listActiveSessions())
                .singleElement()
                .satisfies(session -> {
                    assertThat(session.sessionId()).isEqualTo("visible");
                    assertThat(session.savedServerId()).isEqualTo("profile-1");
                    assertThat(session.connectionState()).isEqualTo("CONNECTED");
                    assertThat(session.selected()).isTrue();
                    assertThat(session.alternateScreen()).isTrue();
                    assertThat(session.specialKeyMode()).isTrue();
                    assertThat(session.remoteHost()).isEqualTo("prod.example.test");
                });
    }

    /**
     * Coordinates the should expose redacted semantic snapshot for mcp sessions helper behavior for the surrounding workflow.
     */
    @Test
    void shouldExposeRedactedSemanticSnapshotForMcpSessions() {
        // Given
        Clock clock = Clock.fixed(Instant.parse("2026-05-28T12:00:00Z"), ZoneOffset.UTC);
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(clock);
        DefaultSessionSemanticModel semanticModel = new DefaultSessionSemanticModel(clock, 10);
        semanticModel.setRemoteHost("prod.example.test");
        semanticModel.recordIdentity(new SessionIdentity(
                "session",
                "profile",
                "prod",
                "prod.example.test",
                22,
                "ops"));
        semanticModel.recordSessionStarted(true);
        semanticModel.recordConnectionState("CONNECTED");
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(
                25,
                "file://other.example.test/srv/app",
                "other.example.test",
                "/srv/app"));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "C", ""));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.shellIntegrationMarker(8, "D", "17"));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.terminalModeChanged("bracketed-paste", true));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.cursorShapeChanged("BAR"));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.hyperlink(20, "https://example.test/ticket", "issue-1", true, 1, 2));
        semanticModel.acceptTerminalEvent(TerminalSemanticEvent.hyperlink(8, "", "", false, 5, 2));
        semanticModel.recordTerminalSize(new TerminalSize(132, 43));
        semanticModel.recordTerminalFocus(true);
        semanticModel.recordAlternateScreen(true);
        semanticModel.recordSpecialKeyMode(false);
        semanticModel.recordParserPlugin("vt-xterm");
        semanticModel.recordTerminalIdentity("xterm-256color", List.of());
        semanticModel.recordFeaturePolicy(SessionFeaturePolicyState.conservative("CONFIRM_MULTILINE"));
        semanticModel.recordHeuristicObservations(List.of(new SemanticObservation(
                "shell.prompt",
                "idle",
                "heuristic-test",
                SemanticObservationConfidence.MEDIUM,
                Instant.parse("2026-05-28T12:00:00Z"),
                Map.of("prompt", "secret"))));
        semanticModel.recordLocalActivity(SessionLocalActivityType.PASTE, "test", Map.of("outcome", "ALLOW"));
        registry.replaceProfiles(Map.of("profile",
                new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", McpAccessPreset.READ_ONLY)));
        registry.register("session", "profile", "prod", "prod.example.test", 22, "ops");
        registry.updateSemanticStateSource("session", semanticModel);

        // When
        var sessions = registry.listActiveSessions();

        // Then
        assertThat(sessions).singleElement()
                            .satisfies(session -> {
                                assertThat(session.semanticSnapshot()
                                                  .sessionId()).isEqualTo("session");
                                assertThat(session.semanticSnapshot()
                                                  .savedServerId()).isEqualTo("profile");
                                assertThat(session.semanticSnapshot()
                                                  .sessionTitle()).isEqualTo("prod");
                                assertThat(session.semanticSnapshot()
                                                  .remoteHost()).isEqualTo("prod.example.test");
                                assertThat(session.semanticSnapshot()
                                                  .remotePort()).isEqualTo(22);
                                assertThat(session.semanticSnapshot()
                                                  .username()).isEqualTo("ops");
                                assertThat(session.semanticSnapshot()
                                                  .identitySource()).isEqualTo("saved-profile");
                                assertThat(session.semanticSnapshot()
                                                  .identityConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .identityObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .sessionStartedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .selected()).isTrue();
                                assertThat(session.semanticSnapshot()
                                                  .lastActivityAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .runtimeSource()).isEqualTo("app-session");
                                assertThat(session.semanticSnapshot()
                                                  .runtimeConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .runtimeObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .connectionState()).isEqualTo("CONNECTED");
                                assertThat(session.semanticSnapshot()
                                                  .connectionStateSource()).isEqualTo("ssh-session");
                                assertThat(session.semanticSnapshot()
                                                  .connectionStateConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .connectionStateObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .shellState()).isEqualTo("COMMAND_FINISHED");
                                assertThat(session.semanticSnapshot()
                                                  .shellStateSource()).isEqualTo("OSC133");
                                assertThat(session.semanticSnapshot()
                                                  .shellStateConfidence()).isEqualTo("MEDIUM");
                                assertThat(session.semanticSnapshot()
                                                  .shellStateObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .lastExitStatus()).isEqualTo(17);
                                assertThat(session.semanticSnapshot()
                                                  .lastExitStatusSource()).isEqualTo("OSC133");
                                assertThat(session.semanticSnapshot()
                                                  .lastExitStatusConfidence()).isEqualTo("MEDIUM");
                                assertThat(session.semanticSnapshot()
                                                  .lastExitStatusObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectoryPath()).isEqualTo("/srv/app");
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectoryHost()).isEqualTo("other.example.test");
                                assertThat(session.semanticSnapshot()
                                                  .expectedHost()).isEqualTo("prod.example.test");
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectoryHostMismatch()).isTrue();
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectorySource()).isEqualTo("OSC7");
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectoryConfidence()).isEqualTo("MEDIUM");
                                assertThat(session.semanticSnapshot()
                                                  .currentDirectoryObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .bracketedPaste()).isTrue();
                                assertThat(session.semanticSnapshot()
                                                  .cursorShape()).isEqualTo("BAR");
                                assertThat(session.semanticSnapshot()
                                                  .mouseMode()).isEqualTo("NONE");
                                assertThat(session.semanticSnapshot()
                                                  .terminalColumns()).isEqualTo(132);
                                assertThat(session.semanticSnapshot()
                                                  .terminalRows()).isEqualTo(43);
                                assertThat(session.semanticSnapshot()
                                                  .terminalSizeSource()).isEqualTo("terminal-panel");
                                assertThat(session.semanticSnapshot()
                                                  .terminalSizeConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .terminalSizeObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .terminalFocused()).isTrue();
                                assertThat(session.semanticSnapshot()
                                                  .terminalFocusSource()).isEqualTo("terminal-panel");
                                assertThat(session.semanticSnapshot()
                                                  .terminalFocusConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .terminalFocusObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .alternateScreen()).isTrue();
                                assertThat(session.semanticSnapshot()
                                                  .alternateScreenSource()).isEqualTo("terminal-panel");
                                assertThat(session.semanticSnapshot()
                                                  .alternateScreenConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .alternateScreenObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .specialKeysSentToServer()).isFalse();
                                assertThat(session.semanticSnapshot()
                                                  .specialKeyModeSource()).isEqualTo("terminal-panel");
                                assertThat(session.semanticSnapshot()
                                                  .specialKeyModeConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .specialKeyModeObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .parserPluginId()).isEqualTo("vt-xterm");
                                assertThat(session.semanticSnapshot()
                                                  .parserPluginSource()).isEqualTo("saved-profile");
                                assertThat(session.semanticSnapshot()
                                                  .parserPluginConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .parserPluginObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .terminalTerm()).isEqualTo("xterm-256color");
                                assertThat(session.semanticSnapshot()
                                                  .terminalEnvironmentVariableNames()).isEmpty();
                                assertThat(session.semanticSnapshot()
                                                  .terminalIdentitySource()).isEqualTo("ssh-terminal-identity");
                                assertThat(session.semanticSnapshot()
                                                  .terminalIdentityConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .terminalIdentityObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .pastePolicy()).isEqualTo("CONFIRM_MULTILINE");
                                assertThat(session.semanticSnapshot()
                                                  .remoteClipboardPolicy()).isEqualTo("ASK");
                                assertThat(session.semanticSnapshot()
                                                  .hyperlinkPolicy()).isEqualTo("IGNORE");
                                assertThat(session.semanticSnapshot()
                                                  .inlineGraphicsPolicy()).isEqualTo("DISABLED");
                                assertThat(session.semanticSnapshot()
                                                  .featurePolicySource()).isEqualTo("saved-profile");
                                assertThat(session.semanticSnapshot()
                                                  .featurePolicyConfidence()).isEqualTo("HIGH");
                                assertThat(session.semanticSnapshot()
                                                  .featurePolicyObservedAt()).isEqualTo(Instant.parse("2026-05-28T12:00:00Z"));
                                assertThat(session.semanticSnapshot()
                                                  .semanticDiscrepancyCount()).isEqualTo(1);
                                assertThat(session.semanticSnapshot()
                                                  .semanticDiscrepancyTypes())
                                        .containsExactly("CURRENT_DIRECTORY_HOST_MISMATCH");
                                assertThat(session.semanticSnapshot()
                                                  .recentTerminalEventTypes())
                                        .containsExactly(
                                                "CURRENT_DIRECTORY",
                                                "SHELL_INTEGRATION_MARKER",
                                                "TERMINAL_MODE_CHANGED",
                                                "CURSOR_SHAPE_CHANGED",
                                                "HYPERLINK");
                                assertThat(session.semanticSnapshot()
                                                  .recentHyperlinkRangeCount()).isEqualTo(1);
                                assertThat(session.semanticSnapshot()
                                                  .recentHyperlinkUriSchemes()).containsExactly("https");
                                assertThat(session.semanticSnapshot()
                                                  .recentCommandTranscriptCount()).isEqualTo(1);
                                assertThat(session.semanticSnapshot()
                                                  .recentFailedCommandCount()).isEqualTo(1);
                                assertThat(session.semanticSnapshot()
                                                  .recentHeuristicObservationCount()).isEqualTo(1);
                                assertThat(session.semanticSnapshot()
                                                  .recentHeuristicObservationKinds()).containsExactly("shell.prompt");
                                assertThat(session.semanticSnapshot()
                                                  .recentLocalActivityTypes()).containsExactly("PASTE");
                            });
    }
}
