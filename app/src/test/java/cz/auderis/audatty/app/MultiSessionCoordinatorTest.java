package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides multi session coordinator test behavior for desktop application code.
 */

class MultiSessionCoordinatorTest {

    /**
     * Coordinates the should create and select independent sessions helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCreateAndSelectIndependentSessions() {
        // Given
        List<FakeTerminalSessionCoordinator> coordinators = new ArrayList<>();
        MultiSessionCoordinator coordinator = new MultiSessionCoordinator((id, panel) -> {
            FakeTerminalSessionCoordinator fake = new FakeTerminalSessionCoordinator(panel);
            coordinators.add(fake);
            return fake;
        });

        // When
        MultiSessionCoordinator.ManagedSession first = coordinator.createSession("first", terminalPanel(), parameters("first"));
        MultiSessionCoordinator.ManagedSession second = coordinator.createSession("second", terminalPanel(), parameters("second"));
        coordinator.selectSession(first.id());

        // Then
        assertThat(coordinator.sessions()).extracting(MultiSessionCoordinator.ManagedSession::title)
                                          .containsExactly("first", "second");
        assertThat(coordinator.selectedSession()).contains(first);
        assertThat(coordinators).extracting(fake -> fake.connectedHost)
                                .containsExactly("first", "second");
    }

    private static TerminalPanel terminalPanel() {
        return new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
    }

    private static SshConnectionParameters parameters(String host) {
        return new SshConnectionParameters(host, 22, "user", new SshAuthentication.Password(new char[0]));
    }

    /**
     * Coordinates the should route selected session actions only to selected session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRouteSelectedSessionActionsOnlyToSelectedSession() {
        // Given
        List<FakeTerminalSessionCoordinator> coordinators = new ArrayList<>();
        MultiSessionCoordinator coordinator = new MultiSessionCoordinator((id, panel) -> {
            FakeTerminalSessionCoordinator fake = new FakeTerminalSessionCoordinator(panel);
            coordinators.add(fake);
            return fake;
        });
        MultiSessionCoordinator.ManagedSession first = coordinator.createSession("first", terminalPanel(), parameters("first"));
        coordinator.createSession("second", terminalPanel(), parameters("second"));
        coordinator.selectSession(first.id());

        // When
        coordinator.disconnectSelectedSession();
        coordinator.reconnectSelectedSession();

        // Then
        assertThat(coordinators.getFirst().disconnectCount).isEqualTo(1);
        assertThat(coordinators.getFirst().reconnectCount).isEqualTo(1);
        assertThat(coordinators.get(1).disconnectCount).isZero();
        assertThat(coordinators.get(1).reconnectCount).isZero();
    }

    /**
     * Coordinates the should remove closed session and select remaining session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRemoveClosedSessionAndSelectRemainingSession() {
        // Given
        List<FakeTerminalSessionCoordinator> coordinators = new ArrayList<>();
        MultiSessionCoordinator coordinator = new MultiSessionCoordinator((id, panel) -> {
            FakeTerminalSessionCoordinator fake = new FakeTerminalSessionCoordinator(panel);
            coordinators.add(fake);
            return fake;
        });
        MultiSessionCoordinator.ManagedSession first = coordinator.createSession("first", terminalPanel(), parameters("first"));
        MultiSessionCoordinator.ManagedSession second = coordinator.createSession("second", terminalPanel(), parameters("second"));
        coordinator.selectSession(first.id());

        // When
        boolean closed = coordinator.closeSession(first.id());

        // Then
        assertThat(closed).isTrue();
        assertThat(coordinator.sessions()).containsExactly(second);
        assertThat(coordinator.selectedSession()).contains(second);
        assertThat(coordinators.getFirst().closeCount).isEqualTo(1);
        assertThat(coordinators.get(1).closeCount).isZero();
    }

    /**
     * Provides fake terminal session coordinator behavior for desktop application code.
     */
    private static final class FakeTerminalSessionCoordinator extends TerminalSessionCoordinator {
        private int disconnectCount;
        private int closeCount;
        private int reconnectCount;
        private String connectedHost;

        private FakeTerminalSessionCoordinator(TerminalPanel terminalPanel) {
            super(terminalPanel, (parameters, initialSize, listener) -> null);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void connect(SshConnectionParameters parameters) {
            connectedHost = parameters.host();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void disconnect() {
            disconnectCount++;
        }

        @Override
        public void reconnect() {
            reconnectCount++;
        }

        @Override
        public void close() {
            closeCount++;
            super.close();
        }
    }
}
