package cz.auderis.audatty.ssh;

import org.apache.sshd.client.session.ClientSession;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Proxy;
import java.net.BindException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that one failing port-forwarding rule does not abort the others or
 * the connection.
 */
class PortForwardingStartupTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            1
            3
            """)
    void shouldReportEachFailedRuleWithoutThrowing(int ruleCount) {
        // Given
        ClientSession session = (ClientSession) Proxy.newProxyInstance(
                ClientSession.class.getClassLoader(),
                new Class<?>[] { ClientSession.class },
                (proxy, method, arguments) -> {
                    throw new BindException("Address already in use");
                });
        List<SshPortForwardingRule> rules = IntStream.range(0, ruleCount)
                                                     .mapToObj(index -> new SshPortForwardingRule(
                                                             "rule-" + index,
                                                             SshPortForwardingKind.LOCAL,
                                                             true,
                                                             "127.0.0.1",
                                                             8080 + index,
                                                             "target.example",
                                                             80))
                                                     .toList();
        List<SshShellSessionEvent> events = new ArrayList<>();

        // When
        List<AutoCloseable> trackers = ApacheMinaSshShellSessionConnector.startPortForwarding(session, rules, events::add);

        // Then
        assertThat(trackers).isEmpty();
        assertThat(events).hasSize(ruleCount)
                          .allSatisfy(event -> {
                              assertThat(event.type()).isEqualTo(SshShellSessionEventType.CONNECTION_STEP);
                              assertThat(event.attributes())
                                      .containsEntry("step", SshShellSessionEvent.PORT_FORWARDING_STEP)
                                      .containsEntry("status", "FAILED")
                                      .containsEntry("detail", "BindException")
                                      .doesNotContainValue("target.example");
                          });
        assertThat(events).extracting(event -> event.attributes()
                                                    .get("rule"))
                          .containsExactlyElementsOf(rules.stream()
                                                          .map(SshPortForwardingRule::name)
                                                          .toList());
    }
}
