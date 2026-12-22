package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.snippets.SnippetInstallSpec;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetInstallCatalogTest {
    @TempDir Path profile;
    private final ServerSnippets.Context context = new ServerSnippets.Context(
            ShellTimeoutSettings.defaults(), Map.of(), dotenv -> dotenv);

    private Path source(SnippetShell shell, String id, String metadata, String body) throws Exception {
        var directory = Files.createDirectories(profile.resolve("snippets").resolve(shell.directory()));
        return Files.writeString(directory.resolve(id + shell.extension()), ("#!/bin/sh\n#~# audatty-snippet: " + id
                + "\n#~# name: Local\n#~# description: Example\n" + metadata + body).replace("\n", "\r\n"));
    }

    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void bundledInstallersDeclareTheirContractForEveryVariant(SnippetShell shell) throws Exception {
        var manual = Set.of("service-status", "service-restart");
        var entries = new SnippetLibrary(profile).list(shell);
        assertThat(entries).isNotEmpty().allSatisfy(entry -> {
            assertThat(entry.issue()).isNull();
            assertThat(entry.installSpec().kind()).isEqualTo(manual.contains(entry.key().id())
                    ? SnippetInstallSpec.Kind.MANUAL_ONLY : SnippetInstallSpec.Kind.INSTALLER);
        });
        assertThat(entries).extracting(entry -> entry.key().id()).filteredOn(manual::contains)
                .hasSize(shell == SnippetShell.GENERIC ? 2 : 0);
    }

    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void pinsRenderedFileForEveryCategory(SnippetShell shell) throws Exception {
        var path = source(shell, "report", "#~# install-type: file\n#~# install-path: ~/My reports/$name\n"
                + "#~# template-type: variables\n", "# @@{title}@@\n");
        var env = Files.writeString(path.resolveSibling(".env"), "title=René's report\n");
        var library = new SnippetLibrary(profile);
        var key = new SnippetLibrary.Key(shell, "report");
        var template = library.load(key);
        var item = ServerSnippets.renderForInstall(library, template, null, context, template.installSpec().suggestedPath());
        var expected = "#!/bin/sh\n# " + shell.quote("René's report") + "\n";
        assertThat(ServerSnippets.render(library, template, null, context)).isEqualTo(shell.prepareCommand(expected));
        Files.writeString(env, "title=changed\n");
        assertThat(item.body()).isEqualTo(expected);
        assertThat(item.key()).isEqualTo(key);
        assertThat(item.source()).isEqualTo(SnippetLibrary.Source.LOCAL);
        assertThat(item.destination()).contains("~/My reports/$name");
        assertThat(item.toString()).doesNotContain("René", "$name");
    }

    @Test
    void rendersUsingTheCapturedHelperAndSelectedDestination() throws Exception {
        var library = new SnippetLibrary(profile);
        var file = source(SnippetShell.BASH, "shell-integration",
                "#~# template-type: shell-integration\n#~# install-type: file\n#~# install-path: ~/suggested\n",
                "@@DIRECTORY_HOOK@@\n");
        var helper = Files.createDirectories(file.resolveSibling("shell-integration.d")).resolve("integration-cwd.sh");
        Files.writeString(helper, "# captured\n");
        var template = library.load(new SnippetLibrary.Key(SnippetShell.BASH, "shell-integration"));
        Files.writeString(helper, "# changed\n");
        var item = ServerSnippets.renderForInstall(library, template, null, context, Optional.of("~/edited"));
        assertThat(item.body()).contains("# captured").doesNotContain("# changed");
        assertThat(item.destination()).contains("~/edited");
        assertThatThrownBy(() -> ServerSnippets.renderForInstall(library, template, null, context, Optional.empty()))
                .hasMessageContaining("Enter an absolute or ~/");
    }

    @Test
    void keepsLegacyOverrideManualAndPicksUpExplicitInstaller() throws Exception {
        var file = source(SnippetShell.BASH, "color-prompt", "", "echo local\n");
        var library = new SnippetLibrary(profile);
        var key = new SnippetLibrary.Key(SnippetShell.BASH, "color-prompt");
        var entry = library.list(key.shell()).stream().filter(e -> key.equals(e.key())).findFirst().orElseThrow();
        assertThat(entry.source()).isEqualTo(SnippetLibrary.Source.LOCAL);
        assertThat(entry.installSpec().kind()).isEqualTo(SnippetInstallSpec.Kind.MANUAL_ONLY);
        assertThatThrownBy(() -> ServerSnippets.renderForInstall(library, library.load(key), null, context, Optional.empty()))
                .hasMessageContaining("manual review");
        Files.writeString(file, Files.readString(file).replace("echo local", "#~# install-type: installer\necho local"));
        var selected = ServerSnippets.renderForInstall(library, library.load(key), null, context, Optional.empty());
        assertThat(selected.spec().kind()).isEqualTo(SnippetInstallSpec.Kind.INSTALLER);
        assertThat(selected.destination()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"#~# install-type: other", "#~# install-path: ~/x", "#~# install-type: file\n#~# install-path: x",
            "#~# install-type: installer\n#~# install-path: ~/x", "#~# install-type: file\n#~# install-type: installer"})
    void reportsMalformedMetadataOnlyOnTheOffendingEntry(String metadata) throws Exception {
        var shell = SnippetShell.GENERIC;
        source(shell, "broken", metadata + "\n", "");
        source(shell, "healthy", "#~# install-type: file\n", "123");
        var entries = new SnippetLibrary(profile).list(shell);
        var broken = entries.stream().filter(e -> e.key().id().equals("broken")).findFirst().orElseThrow();
        assertThat(broken.issue().reason()).isEqualTo("INVALID_SNIPPET_HEADER");
        assertThat(broken.issue().getMessage()).contains("broken.sh:" + (4 + metadata.lines().count()));
        var healthy = entries.stream().filter(e -> e.key().id().equals("healthy")).findFirst().orElseThrow();
        assertThat(healthy.issue()).isNull();
        assertThat(healthy.installSpec().kind()).isEqualTo(SnippetInstallSpec.Kind.FILE);
        assertThat(healthy.installSpec().suggestedPath()).isEmpty();
    }
}
