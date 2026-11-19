package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;

class SnippetInstallPreparationTest {
    @TempDir Path profile;
    private final ServerSnippets.Context context = new ServerSnippets.Context(
            ShellTimeoutSettings.defaults(), Map.of(), values -> values);

    @ParameterizedTest
    @ValueSource(strings = {"Changed name", "Changed description"})
    void rejectsMetadataChangedSinceSelection(String changed) throws Exception {
        var file = write("Demo", "Description", "printf private-value\n");
        var library = new SnippetLibrary(profile);
        var entry = library.list(SnippetShell.GENERIC).stream().filter(e -> e.key().id().equals("demo")).findFirst().orElseThrow();
        Files.writeString(file, Files.readString(file).replace(changed.endsWith("name") ? "name: Demo" : "description: Description",
                changed.endsWith("name") ? "name: Changed name" : "description: Changed description"));
        assertThatThrownBy(() -> SnippetInstallPreparation.capture(library,
                List.of(new SnippetInstallPreparation.Selection(entry, Optional.of("~/chosen"))), null, context))
                .isInstanceOf(SnippetFailure.class).hasMessageContaining("Reopen");
    }

    @Test
    void capturesBytesAndEditedDestinationWithoutExposingThem() throws Exception {
        var file = write("Demo", "Description", "printf private-value\n");
        var library = new SnippetLibrary(profile);
        var entry = library.list(SnippetShell.GENERIC).stream().filter(e -> e.key().id().equals("demo")).findFirst().orElseThrow();
        var request = SnippetInstallPreparation.capture(library,
                List.of(new SnippetInstallPreparation.Selection(entry, Optional.of("~/chosen"))), null, context);
        Files.writeString(file, "changed after capture");
        assertThat(request.items()).singleElement().satisfies(item -> {
            assertThat(item.body()).contains("private-value");
            assertThat(item.destination()).contains("~/chosen");
        });
        assertThat(request.toString()).doesNotContain("private-value", "~/chosen");
        assertThatThrownBy(() -> request.items().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void requiresAKeyForPublicKeySelection() throws Exception {
        var library = new SnippetLibrary(profile);
        var entry = library.list(SnippetShell.BASH).stream().filter(e -> e.key().id().equals("public-key")).findFirst().orElseThrow();
        assertThatThrownBy(() -> SnippetInstallPreparation.capture(library,
                List.of(new SnippetInstallPreparation.Selection(entry, Optional.empty())), null, context))
                .isInstanceOf(SnippetFailure.class).hasMessageContaining("public-key");
    }

    private Path write(String name, String description, String body) throws Exception {
        var file = profile.resolve("snippets/generic/demo.sh");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#~# audatty-snippet: demo\n#~# name: " + name
                + "\n#~# description: " + description + "\n#~# install-type: file\n" + body);
        return file;
    }

    @Test
    void requiresDiscoveryForALocalInstallerEvenWithBundledMetadata() throws Exception {
        var library = new SnippetLibrary(profile);
        library.exportBuiltIns();
        var entry = library.list(SnippetShell.BASH).stream().filter(e -> e.key().id().equals("shell-integration")).findFirst().orElseThrow();
        var request = SnippetInstallPreparation.capture(library,
                List.of(new SnippetInstallPreparation.Selection(entry, Optional.empty())), null, context);
        assertThat(request.items().getFirst().requiresForegroundDiscovery()).isTrue();
        assertThat(request.items().getFirst().inputDigests()).containsKey("source");
    }
}
