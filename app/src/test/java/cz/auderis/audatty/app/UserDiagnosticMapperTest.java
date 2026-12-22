package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.UserDiagnosticMapper;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;

import cz.auderis.audatty.ssh.ApacheMinaSshShellSessionConnector;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectCleanupException;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshReviewedRoute;
import cz.auderis.audatty.ssh.SshRouteException;
import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Provides user diagnostic mapper test behavior for desktop application code.
 */

class UserDiagnosticMapperTest {

    private final UserDiagnosticMapper mapper = new UserDiagnosticMapper();

    private static Stream<Arguments> exceptionCases() {
        return Stream.of(
                Arguments.of(new UnknownHostException("missing"), "Network Failure"),
                Arguments.of(new ConnectException("refused"), "Network Failure"),
                Arguments.of(new SecurityException("changed host key"), "Host-Key Failure"));
    }

    /**
     * Coordinates the message cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> messageCases() {
        return Stream.of(
                Arguments.of("Authentication failed", "Authentication Failure"),
                Arguments.of("known_hosts mismatch", "Host-Key Failure"),
                Arguments.of("Private key file missing", "Private-Key Failure"),
                Arguments.of("channel open failed", "Channel Failure"));
    }

    @ParameterizedTest
    @MethodSource("exceptionCases")
    void shouldMapExceptions(Throwable failure, String expectedTitle) {
        assertThat(mapper.map(failure)
                         .title()).isEqualTo(expectedTitle);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            Network Failure, failure.network
            Authentication Failure, failure.authentication
            Private-Key Failure, failure.authentication
            Host-Key Failure, failure.host-key
            Port Forwarding Failure, failure.forwarding
            SSH Route Failure, failure.route
            SSH Configuration, failure.configuration
            Channel Failure, session.failure
            """)
    void namesTheHelpForEachKindOfFailure(String title, String surface) {
        assertThat(new UserDiagnostic(title, "Reason").helpSurface()).isEqualTo(surface);
    }

    @ParameterizedTest
    @MethodSource("recoverableNetworkCases")
    void givesTheSameRecoveryTextToTheDialogAndLog(Throwable failure, String action) {
        var diagnostic = mapper.map(failure);
        assertThat(diagnostic.message()).contains(action).doesNotContain("untrusted-payload");
        assertThat(diagnostic.safeLogMessage()).isEqualTo(diagnostic.message());
    }

    private static Stream<Arguments> recoverableNetworkCases() {
        return Stream.of(
                Arguments.of(new UnknownHostException("untrusted-payload"), "Check the profile's host name"),
                Arguments.of(new ConnectException("untrusted-payload"), "Check the configured port"),
                Arguments.of(new SocketTimeoutException("untrusted-payload"), "Check the network or VPN"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void mapsTheRouteCancellationThroughWrappersWithoutLeakingDetails(boolean cleanupFailed, @TempDir Path directory) {
        var credentials = new SshAuthentication.Password("credential-sentinel".toCharArray());
        var hop = new SshReviewedRoute.Hop("destination-sentinel", 22, "account-sentinel",
                "SHA256:" + "A".repeat(43), credentials);
        var parameters = new SshConnectionParameters(hop.host(), hop.port(), hop.account(), credentials)
                .withReviewedRoute(new SshReviewedRoute("<html>route-sentinel</html>", List.of(), hop, () -> false));
        var policy = new HostKeyPolicy(new FileKnownHostsStore(directory.resolve("known_hosts")),
                _ -> { throw new AssertionError("Unapproved route must stop before verification"); });
        var connector = new ApacheMinaSshShellSessionConnector(new SshClientFactory(), policy);
        var cancelled = assertThrows(SshRouteException.class,
                () -> connector.connect(parameters, new TerminalSize(80, 24), _ -> {}));
        var failure = cleanupFailed
                ? new SshConnectCleanupException(cancelled, new IOException("cleanup-payload-sentinel"))
                : cancelled;

        assertThat(mapper.map(new IOException("wrapper-payload-sentinel", failure)))
                .isEqualTo(new UserDiagnostic("SSH Route Cancelled", "SSH route cancelled at hop 1."));
    }

    /**
     * Coordinates the exception cases helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("messageCases")
    void shouldMapFailureMessages(String message, String expectedTitle) {
        assertThat(mapper.mapMessage(message)
                         .title()).isEqualTo(expectedTitle);
    }
}
