package cz.auderis.audatty.app;

import cz.auderis.audatty.app.guard.SafetyNet.Check;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshReviewedRoute;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class DesktopSafetyNetsTest {
    @ParameterizedTest
    @CsvSource({
            "START, , 22", "TEST, , 22", "KEEP, , 22", "RESTORE, , 22", "DEADLINE, , 22",
            "KEEP, 22, 22",
            "START, 2222, 22 2222", "TEST, 2222, 2222", "KEEP, 2222, 2222",
            "RESTORE, 2222, 2222 22", "DEADLINE, 2222, 22 2222"})
    void shouldProveTheNewPortBeforeItKeepsAChange(Check check, Integer after, String ports) {
        var expected = Arrays.stream(ports.split(" ")).map(Integer::valueOf).toList();

        assertThat(DesktopSafetyNets.ports(check, 22, after == null ? OptionalInt.empty() : OptionalInt.of(after)))
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldMoveOnlyTheDestinationToAnotherPort(boolean routed) {
        var authentication = new SshAuthentication.Password("secret".toCharArray());
        var bastion = new SshReviewedRoute.Hop("bastion", 2022, "jump", "SHA256:" + "b".repeat(43), authentication);
        var destination = new SshReviewedRoute.Hop("server", 22, "ops", "SHA256:" + "d".repeat(43), authentication);
        var parameters = new SshConnectionParameters("server", 22, "ops", authentication);
        if (routed) {
            parameters = parameters.withReviewedRoute(
                    new SshReviewedRoute("lab", List.of(bastion), destination, () -> true));
        }

        var moved = DesktopSafetyNets.onPort(parameters, 2222);

        assertThat(moved.port()).isEqualTo(2222);
        if (routed) {
            assertThat(moved.reviewedRoute().bastions()).containsExactly(bastion);
            assertThat(moved.reviewedRoute().destination().port()).isEqualTo(2222);
            assertThat(moved.reviewedRoute().destination().verifiedHostFingerprint())
                    .isEqualTo(destination.verifiedHostFingerprint());
        } else {
            assertThat(moved.reviewedRoute()).isNull();
        }
    }
}
