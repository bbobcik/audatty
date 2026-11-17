package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SftpSessionActivityStoreTest {
    @Test
    void activityKeepsItsEndpointAndAttempt() {
        Instant observed = Instant.parse("2026-11-17T00:00:00Z");
        var store = new SftpSessionActivityStore(Clock.fixed(observed, ZoneOffset.UTC));
        Object first = new Object();
        Object second = new Object();
        var download = store.capture("tab-1", first, () -> true);
        var upload = store.capture("tab-2", second, () -> true);
        download.accept(SftpTransferActivity.started("DOWNLOAD", true));
        upload.accept(SftpTransferActivity.started("UPLOAD", true).completed(12, 12));
        assertThat(store.list("tab-1", first)).singleElement().satisfies(event -> {
            assertThat(event.observedAt()).isEqualTo(observed);
            assertThat(event.direction()).isEqualTo("DOWNLOAD");
            assertThat(event.totalBytes()).isNull();
        });
        assertThat(store.list("tab-2", second)).singleElement().satisfies(event -> {
            assertThat(event.direction()).isEqualTo("UPLOAD");
            assertThat(event.transferredBytes()).isEqualTo(12);
        });

        Object replacement = new Object();
        store.invalidate("tab-1");
        store.capture("tab-1", replacement, () -> true);
        download.accept(SftpTransferActivity.started("DOWNLOAD", false).cancelled(8, 20));
        assertThat(store.list("tab-1", replacement)).isEmpty();
        assertThat(store.list("tab-1", first)).isEmpty();
        assertThat(store.list("tab-2", first)).isEmpty();
    }

    @Test
    void evictedJournalCannotBeRepopulatedByItsOldCallback() {
        var store = new SftpSessionActivityStore(Clock.systemUTC());
        var first = new Object();
        var old = store.capture("old", first, () -> true);
        var activity = SftpTransferActivity.started("UPLOAD", false);
        old.accept(activity);
        for (int i = 0; i < 256; i++) store.capture("other-" + i, new Object(), () -> true).accept(activity);
        old.accept(activity);
        assertThat(store.list("old", first)).isEmpty();

        var recent = new Object();
        var callback = store.capture("recent", recent, () -> true);
        for (int i = 0; i < 50; i++) callback.accept(activity.completed(i, 50));
        var results = store.list("recent", recent);
        assertThat(results).hasSize(32);
        assertThat(results.getFirst().transferredBytes()).isEqualTo(49);
        assertThat(results.getLast().transferredBytes()).isEqualTo(18);
    }
}
