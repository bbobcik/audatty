package cz.auderis.audatty.app.gui.forwarding;

import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NamedForwardingDialogTest {
    @ParameterizedTest
    @CsvSource({"LOCAL,READY,127.0.0.1,false,http://127.0.0.1:2280/",
            "LOCAL,READY,::1,true,https://[::1]:2280/", "LOCAL,READY,0.0.0.0,true,",
            "LOCAL,STOPPING,127.0.0.1,true,", "REMOTE,READY,127.0.0.1,true,", "DYNAMIC,READY,127.0.0.1,true,"})
    void createsBrowserEndpointsOnlyForReadyLocalForwarding(SshPortForwardingKind kind, NamedForwarding.State state,
                                                             String host, boolean https, String expected) {
        var rule = new SshPortForwardingRule("Service", kind, true, host, 2280, "fixture", 80);
        var status = new NamedForwarding.Status(new NamedForwarding.Key("fixture-profile", rule), state, "", new UUID(0, 1));
        var endpoint = NamedForwardingDialog.webEndpoint(status, https);
        if (expected == null) {
            assertThat(endpoint).isEmpty();
        } else {
            assertThat(endpoint).contains(URI.create(expected));
        }
    }
}
