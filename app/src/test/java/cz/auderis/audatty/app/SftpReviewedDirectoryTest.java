package cz.auderis.audatty.app;

import cz.auderis.audatty.app.sftp.SftpInitialDirectory;

import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SftpReviewedDirectoryTest {
    private static final Instant OBSERVED_AT = Instant.parse("2026-05-29T12:00:00Z");

    @ParameterizedTest
    @CsvSource(textBlock = """
            remote.test, /srv/app, remote.test, 22, user, 0, true, true
            REMOTE.test, /srv/app, remote.test, 22, user, 899, true, true
            other.test, /srv/app, remote.test, 22, user, 0, true, true
            '', /srv/app, remote.test, 22, user, 0, true, true
            other.test, /srv/app, other.test, 22, user, 0, true, false
            remote.test, srv/app, remote.test, 22, user, 0, true, false
            remote.test, '/srv/app ', remote.test, 22, user, 0, true, true
            other.test, /srv/app, remote.test, 222, user, 0, true, false
            other.test, /srv/app, remote.test, 22, other, 0, true, false
            other.test, /srv/app, remote.test, 22, user, 900, true, false
            remote.test, /srv/app, remote.test, 22, user, -1, true, false
            remote.test, /srv/app, remote.test, 22, user, 0, false, false
            """)
    void suggestsOnlyARecentDirectoryForTheCapturedTarget(String announcedHost, String path, String targetHost, int port,
                                                            String account, long age, boolean live, boolean eligible) {
        var source = new DefaultSessionSemanticModel(Clock.fixed(OBSERVED_AT, ZoneOffset.UTC), 10);
        source.recordIdentity(new SessionIdentity("session", "profile", "label", "remote.test", 22, "user"));
        source.recordConnectionState("CONNECTED");
        source.setRemoteHost("remote.test");
        source.acceptTerminalEvent(TerminalSemanticEvent.currentDirectory(12, "file://" + announcedHost + path,
                announcedHost, path));
        var parameters = new SshConnectionParameters(targetHost, port, account, new SshAuthentication.Password(new char[0]));

        var result = SftpInitialDirectory.reviewable(source.snapshot(), parameters, OBSERVED_AT.plusSeconds(age), live);
        if (eligible) {
            assertThat(result.map(directory -> directory.path())).contains(path);
        } else {
            assertThat(result).isEmpty();
        }
    }
}
