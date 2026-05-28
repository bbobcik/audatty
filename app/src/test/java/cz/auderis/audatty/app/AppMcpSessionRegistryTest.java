package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class AppMcpSessionRegistryTest {

    @Test
    void shouldExposeOnlySessionsWhoseProfileAllowsMcpAccess() {
        // Given
        AppMcpSessionRegistry registry = new AppMcpSessionRegistry(Clock.fixed(Instant.parse("2026-05-28T12:00:00Z"), ZoneOffset.UTC));
        registry.register("visible", "profile-1", "prod", "prod.example.test", 22, "ops", true);
        registry.register("hidden", "profile-2", "dev", "dev.example.test", 22, "dev", false);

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
}
