package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.settings.SftpNavigationPreferences.*;
import cz.auderis.audatty.ssh.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static cz.auderis.audatty.app.gui.sftp.SftpNavigation.NavigationCause.*;
import static cz.auderis.audatty.app.gui.sftp.SftpNavigation.Side.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpNavigationTest {
    private static final SftpEndpoint REMOTE = new SftpEndpoint.Remote(
            new SshConnectionParameters("fixture.test", 22, "user", new SshAuthentication.Password(new char[0])));
    private final List<String> requests = new ArrayList<>();
    private final List<SftpNavigation.Side> invalidated = new ArrayList<>();
    private final SftpNavigation navigation = new SftpNavigation(
            (side, path, cause) -> requests.add(side + ":" + path + ":" + cause), invalidated::add);

    @Test
    void shouldIgnoreFailedAndSupersededListings() {
        navigation.committed(LEFT, remote("/etc"), INITIAL);
        navigation.committed(LEFT, remote("/etc/service"), DIRECT);
        navigation.failed(LEFT, DIRECT);
        navigation.committed(LEFT, remote("/etc/service"), REFRESH);

        assertThat(navigation.history(LEFT)).containsExactly(remote("/etc"), remote("/etc/service"));
        navigation.back(LEFT);
        assertThat(requests).containsExactly("LEFT:/etc:HISTORY");
        navigation.committed(LEFT, remote("/etc"), HISTORY);
        navigation.forward(LEFT);
        assertThat(requests).containsExactly("LEFT:/etc:HISTORY", "LEFT:/etc/service:HISTORY");
    }

    @Test
    void shouldPauseLinkAndKeepLastGoodOppositeListing() {
        navigation.committed(LEFT, remote("/etc"), INITIAL);
        navigation.committed(RIGHT, remote("/srv"), INITIAL);
        assertThat(navigation.setLinked(true)).isTrue();

        navigation.committed(LEFT, remote("/etc/service"), DIRECT);
        navigation.failed(RIGHT, LINKED);

        assertThat(requests).containsExactly("RIGHT:/srv/service:LINKED");
        assertThat(navigation.current(RIGHT)).contains(remote("/srv"));
        assertThat(navigation.linked()).isFalse();
    }

    @Test
    void shouldInvalidatePendingFollowWhenReturningToCommittedOppositePath() {
        navigation.committed(LEFT, remote("/etc"), INITIAL);
        navigation.committed(RIGHT, remote("/srv"), INITIAL);
        navigation.setLinked(true);
        navigation.committed(LEFT, remote("/etc/service"), DIRECT);
        navigation.committed(LEFT, remote("/etc"), DIRECT);

        assertThat(requests).containsExactly("RIGHT:/srv/service:LINKED");
        assertThat(invalidated).containsExactly(RIGHT);
        assertThat(navigation.current(RIGHT)).contains(remote("/srv"));
    }

    @Test
    void shouldRequireMatchingSelectedEndpointsForPair() {
        var left = new EndpointKey("node", "host", 22, "user");
        var other = new EndpointKey("second", "other", 22, "user");
        var pair = new Bookmark("Pair", new Location(left, "/srv"), new Location(other, "/backup"));

        assertThat(navigation.openBookmark(pair, LEFT, left, EndpointKey.local())).isFalse();
        assertThat(requests).isEmpty();
        assertThat(navigation.openBookmark(pair, LEFT, left, other)).isTrue();
        assertThat(requests).containsExactly("LEFT:/srv:BOOKMARK", "RIGHT:/backup:BOOKMARK");
    }

    private static SftpLocation remote(String path) { return new SftpLocation(REMOTE, path); }
}
