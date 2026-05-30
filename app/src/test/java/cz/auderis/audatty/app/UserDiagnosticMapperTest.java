package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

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
