package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshReviewedRoute;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewedSshRouteDialogTest {
    @Test
    void showsOrderedEndpointsAccountsAndPinsWithoutCredentialPaths() {
        var route = new SshReviewedRoute("Fixture route",
                List.of(hop("first", "bastion-one.example.test", 22, 'A'), hop("second", "bastion-two.example.test", 2202, 'B')),
                hop("oper", "2001:db8::1", 2203, 'C'), () -> true);

        assertThat(ReviewedSshRouteDialog.format(route))
                .containsSubsequence("Fixture route", "Bastion 1", "first@bastion-one.example.test:22", "SHA256:" + "A".repeat(43),
                        "Bastion 2", "second@bastion-two.example.test:2202", "SHA256:" + "B".repeat(43),
                        "Destination", "oper@[2001:db8::1]:2203", "SHA256:" + "C".repeat(43))
                .doesNotContain("fixture-private-key");
    }

    private static SshReviewedRoute.Hop hop(String account, String host, int port, char fingerprintCharacter) {
        return new SshReviewedRoute.Hop(host, port, account, "SHA256:" + String.valueOf(fingerprintCharacter).repeat(43),
                new SshAuthentication.PublicKeyFile(Path.of("fixture-private-key-" + account)));
    }
}
