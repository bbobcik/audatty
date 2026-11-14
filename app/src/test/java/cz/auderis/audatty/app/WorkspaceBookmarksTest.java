package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
}
