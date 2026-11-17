package cz.auderis.audatty.ssh;

import org.apache.sshd.client.future.AuthFuture;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.SshException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class SshSessionAuthenticationTest {
    private static final String MARKER = "synthetic-auth-secret-fixture";
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    @Test
    void interruptCheckRetainsTheInterruptFlag() {
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(SshInterruption::check).isInstanceOf(InterruptedIOException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    static Stream<Arguments> failures() {
        return Stream.of(
                arguments(new SshException(SshConstants.SSH2_DISCONNECT_NO_MORE_AUTH_METHODS_AVAILABLE, MARKER),
                        "SSH authentication was rejected", IOException.class),
                arguments(new SshException(MARKER, new TimeoutException(MARKER)),
                        "SSH authentication timed out", IOException.class),
                arguments(new IllegalArgumentException(MARKER),
                        "SSH authentication failed", IOException.class),
                arguments(new InterruptedIOException(MARKER),
                        "SSH authentication was interrupted", InterruptedIOException.class));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void onlyReturnsSafeFailureDetailsAndReleasesIdentityOnRetry(Throwable failure, String detail, Class<?> expectedType) throws IOException {
        List<String> calls = new ArrayList<>();
        AuthFuture future = proxy(AuthFuture.class, (target, method, arguments) -> {
            assertThat(method.getName()).isEqualTo("verify");
            assertThat(arguments[0]).isEqualTo(TIMEOUT);
            if (calls.size() == 1) {
                var suppressed = new IllegalArgumentException(MARKER);
                failure.addSuppressed(suppressed);
                throw failure;
            }
            return target;
        });
        ClientSession session = proxy(ClientSession.class, (_, method, arguments) -> switch (method.getName()) {
            case "addPasswordIdentity", "removePasswordIdentity" -> {
                assertThat(arguments).containsExactly(MARKER);
                calls.add(method.getName());
                yield null;
            }
            case "auth" -> future;
            default -> throw new AssertionError("Unexpected call: " + method.getName());
        });
        var authentication = new SshAuthentication.Password(MARKER.toCharArray());

        Throwable reported = catchThrowable(() -> SshSessionAuthentication.authenticate(
                session, authentication, TIMEOUT, SshConnectionPurpose.SHELL));
        assertThat(reported).isInstanceOf(expectedType).hasMessage(detail).hasNoCause().hasNoSuppressedExceptions();
        SshSessionAuthentication.authenticate(session, authentication, TIMEOUT, SshConnectionPurpose.SHELL);
        assertThat(calls).containsExactly("addPasswordIdentity", "removePasswordIdentity", "addPasswordIdentity", "removePasswordIdentity");
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
