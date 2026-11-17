package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceBookmarksTest {
    @TempDir Path profile;

    @Test
    void restoresOnlySourceQualifiedSavedReferencesAndPreservesAValidFileOnRejection() throws Exception {
        var bookmarks = new WorkspaceBookmarks(profile);
        var local = ConnectionOpenIntent.parse("server:internal:fixture");
        var imported = ConnectionOpenIntent.parse("server:ssh-config:fixture");
        bookmarks.save("Operations", List.of(local, imported));
        byte[] accepted = Files.readAllBytes(profile.resolve("workspace-bookmarks-v1.txt"));
        assertThat(new WorkspaceBookmarks(profile).read().get("Operations")).containsExactly(local, imported);
        assertThatThrownBy(() -> bookmarks.save("bad\tname", List.of(local))).isInstanceOf(java.io.IOException.class);
        assertThat(Files.readAllBytes(profile.resolve("workspace-bookmarks-v1.txt"))).isEqualTo(accepted);
    }

    @Test
    void rejectsAnUnreviewedReplacementAndPreservesTheExistingBookmark() throws Exception {
        var bookmarks = new WorkspaceBookmarks(profile);
        var first = ConnectionOpenIntent.parse("server:internal:first");
        var second = ConnectionOpenIntent.parse("server:internal:second");
        bookmarks.save("Operations", List.of(first));
        byte[] before = Files.readAllBytes(profile.resolve("workspace-bookmarks-v1.txt"));
        assertThatThrownBy(() -> new WorkspaceBookmarks(profile).save("Operations", List.of(second)))
                .isInstanceOf(java.io.IOException.class);
        assertThat(Files.readAllBytes(profile.resolve("workspace-bookmarks-v1.txt"))).isEqualTo(before);
    }

    @Test
    void rejectsAReplacementWhenTheReviewedValueChanged() throws Exception {
        var bookmarks = new WorkspaceBookmarks(profile);
        var first = List.of(ConnectionOpenIntent.parse("server:internal:first"));
        var newer = List.of(ConnectionOpenIntent.parse("server:internal:newer"));
        var edited = List.of(ConnectionOpenIntent.parse("server:ssh-config:edited"));
        bookmarks.save("Operations", first);
        var reviewed = Optional.of(bookmarks.read().get("Operations"));
        new WorkspaceBookmarks(profile).save("Operations", newer, reviewed);
        assertThatThrownBy(() -> bookmarks.save("Operations", edited, reviewed)).isInstanceOf(WorkspaceBookmarks.Conflict.class);
        assertThat(bookmarks.read()).containsEntry("Operations", newer);
    }
}
