package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionConnectionStep;
import cz.auderis.audatty.app.semantic.SessionConnectionHealth;
import cz.auderis.audatty.app.semantic.SessionCommandTranscriptEntry;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionHyperlinkRange;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionSemanticDiscrepancy;
import cz.auderis.audatty.app.semantic.SessionSemanticProvenance;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SessionShellState;
import cz.auderis.audatty.app.semantic.SessionTerminalIdentity;
import cz.auderis.audatty.app.semantic.SessionTerminalFeatures;
import cz.auderis.audatty.app.semantic.SemanticObservation;
import cz.auderis.audatty.app.semantic.SemanticObservationConfidence;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides session semantic diagnostics formatter test behavior for desktop application code.
 */

class SessionSemanticDiagnosticsFormatterTest {

    /**
     * Coordinates the snapshot cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> snapshotCases() {
        return Stream.of(
                Arguments.of(
                        new SessionSemanticSnapshot(
                                Optional.of(new SessionIdentity(
                                        "session-1",
                                        "profile-1",
                                        "prod",
                                        "prod.example.test",
                                        22,
                                        "ops")),
                                Optional.of(new SessionSemanticProvenance(
                                        "saved-profile",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(Instant.parse("2026-05-29T12:00:00Z")),
                                Optional.of(true),
                                Optional.of(Instant.parse("2026-05-29T12:00:01Z")),
                                Optional.of(new SessionSemanticProvenance(
                                        "app-session",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:01Z"))),
                                Optional.of("CONNECTED"),
                                Optional.of(new SessionSemanticProvenance(
                                        "ssh-session",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                new SessionConnectionHealth(
                                        128,
                                        64,
                                        Optional.of(Instant.parse("2026-05-29T12:00:00Z")),
                                        Optional.of(Instant.parse("2026-05-29T12:00:00Z")),
                                        1),
                                Optional.of(new SessionCurrentDirectory(
                                        "file://other.example.test/srv/app",
                                        "other.example.test",
                                        "/srv/app",
                                        "prod.example.test",
                                        true,
                                        Instant.parse("2026-05-29T12:00:00Z"),
                                        new SessionSemanticProvenance(
                                                "OSC7",
                                                SemanticObservationConfidence.MEDIUM,
                                                Instant.parse("2026-05-29T12:00:00Z")))),
                                SessionShellState.COMMAND_FINISHED,
                                Optional.of(new SessionSemanticProvenance(
                                        "OSC133",
                                        SemanticObservationConfidence.MEDIUM,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(17),
                                Optional.of(new SessionSemanticProvenance(
                                        "OSC133",
                                        SemanticObservationConfidence.MEDIUM,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                new SessionTerminalFeatures(true, "BAR", true, false, "ANY_EVENT"),
                                Optional.of(new TerminalSize(132, 43)),
                                Optional.of(new SessionSemanticProvenance(
                                        "terminal-panel",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(true),
                                Optional.of(new SessionSemanticProvenance(
                                        "terminal-panel",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(true),
                                Optional.of(new SessionSemanticProvenance(
                                        "terminal-panel",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(false),
                                Optional.of(new SessionSemanticProvenance(
                                        "terminal-panel",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of("vt-xterm"),
                                Optional.of(new SessionSemanticProvenance(
                                        "saved-profile",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Optional.of(new SessionTerminalIdentity(
                                        "xterm-256color",
                                        List.of(),
                                        new SessionSemanticProvenance(
                                                "ssh-terminal-identity",
                                                SemanticObservationConfidence.HIGH,
                                                Instant.parse("2026-05-29T12:00:00Z")))),
                                Optional.of(SessionFeaturePolicyState.conservative("CONFIRM_MULTILINE")),
                                Optional.of(new SessionSemanticProvenance(
                                        "saved-profile",
                                        SemanticObservationConfidence.HIGH,
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                Instant.parse("2026-05-29T12:00:01Z"),
                                List.of(new SessionSemanticDiscrepancy(
                                        "CURRENT_DIRECTORY_HOST_MISMATCH",
                                        "WARNING",
                                        "OSC7",
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                List.of(new SessionConnectionStep(
                                        "AUTHENTICATED",
                                        "SUCCEEDED",
                                        "ssh-session",
                                        "",
                                        Instant.parse("2026-05-29T12:00:00Z"))),
                                List.of(
                                        TerminalSemanticEvent.currentDirectory(30, "file://other.example.test/srv/app", "other.example.test", "/srv/app"),
                                        TerminalSemanticEvent.shellIntegrationMarker(8, "D", "17")),
                                List.of(new SessionHyperlinkRange(
                                        "https://example.test/ticket",
                                        "issue-1",
                                        1,
                                        2,
                                        5,
                                        2,
                                        Instant.parse("2026-05-29T12:00:00Z"),
                                        new SessionSemanticProvenance(
                                                "OSC8",
                                                SemanticObservationConfidence.MEDIUM,
                                                Instant.parse("2026-05-29T12:00:00Z")))),
                                List.of(new SessionCommandTranscriptEntry(
                                        1,
                                        "prod.example.test",
                                        "/srv/app",
                                        Instant.parse("2026-05-29T12:00:00Z"),
                                        Instant.parse("2026-05-29T12:00:02Z"),
                                        17,
                                        128,
                                        256,
                                        true,
                                        new SessionSemanticProvenance(
                                                "OSC133",
                                                SemanticObservationConfidence.MEDIUM,
                                                Instant.parse("2026-05-29T12:00:02Z")))),
                                List.of(new SemanticObservation(
                                        "shell.prompt",
                                        "idle",
                                        "heuristic-test",
                                        SemanticObservationConfidence.MEDIUM,
                                        Instant.parse("2026-05-29T12:00:00Z"),
                                        java.util.Map.of("prompt", "secret"))),
                                List.of()),
                        "shell.prompt source=heuristic-test confidence=MEDIUM"),
                Arguments.of(
                        SessionSemanticSnapshot.empty(Instant.parse("2026-05-29T12:00:01Z")),
                        "Path: unknown"));
    }

    /**
     * Coordinates the should format session semantic snapshot helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("snapshotCases")
    void shouldFormatSessionSemanticSnapshot(SessionSemanticSnapshot snapshot, String expectedText) {
        // Given
        SessionSemanticDiagnosticsFormatter formatter = new SessionSemanticDiagnosticsFormatter();

        // When
        String diagnostics = formatter.format(snapshot);

        // Then
        assertThat(diagnostics).contains(expectedText);
        assertThat(diagnostics).doesNotContain("file://");
        assertThat(diagnostics).doesNotContain("https://example.test");
        assertThat(diagnostics).doesNotContain("parameters=");
        assertThat(diagnostics).doesNotContain("secret");
    }

}
