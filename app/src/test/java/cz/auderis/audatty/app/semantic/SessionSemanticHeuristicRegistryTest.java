package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides session semantic heuristic registry test behavior for semantic session code.
 */

class SessionSemanticHeuristicRegistryTest {

    /**
     * Coordinates the should collect normalized observations from registered heuristics helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCollectNormalizedObservationsFromRegisteredHeuristics() {
        // Given
        Instant observedAt = Instant.parse("2026-05-29T12:00:00Z");
        SemanticHeuristicContext context = new SemanticHeuristicContext(
                Optional.of("profile-1"),
                Optional.of("server.example"),
                new TerminalScreen(new TerminalSize(10, 2), 10),
                observedAt);
        SessionSemanticHeuristicRegistry registry = new SessionSemanticHeuristicRegistry(List.of(new FixedHeuristic()));

        // When
        List<SemanticObservation> observations = registry.observe(context);

        // Then
        assertThat(observations).singleElement()
                                .satisfies(observation -> {
                                    assertThat(observation.kind()).isEqualTo("shell.prompt");
                                    assertThat(observation.value()).isEqualTo("idle");
                                    assertThat(observation.source()).isEqualTo("fixed-test");
                                    assertThat(observation.confidence()).isEqualTo(SemanticObservationConfidence.HIGH);
                                    assertThat(observation.observedAt()).isEqualTo(observedAt);
                                    assertThat(observation.evidence()).containsEntry("profileId", "profile-1");
                                });
    }

    /**
     * Provides fixed heuristic behavior for semantic session code.
     */
    private static final class FixedHeuristic implements SessionSemanticHeuristic {

        @Override
        public List<SemanticObservation> observe(SemanticHeuristicContext context) {
            return List.of(new SemanticObservation(
                    "shell.prompt",
                    "idle",
                    id(),
                    SemanticObservationConfidence.HIGH,
                    context.observedAt(),
                    Map.of("profileId", context.profileId()
                                               .orElse(""))));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String id() {
            return "fixed-test";
        }

    }

}
