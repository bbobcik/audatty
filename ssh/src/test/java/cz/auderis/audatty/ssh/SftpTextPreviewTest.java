package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static cz.auderis.audatty.ssh.SftpCopyPlan.Reason.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpTextPreviewTest {
    @TempDir Path temp;

    @ParameterizedTest
    @MethodSource("cases")
    void shouldApplyExistingTextLimits(Case fixture) throws Exception {
        var target = temp.resolve("sample");
        Files.write(target, fixture.bytes());
        var parent = temp.toRealPath();
        var filesystem = new SftpFileSystem.Local();
        var entry = filesystem.list(parent.toString()).getFirst();
        if (fixture.symlink()) {
            entry = new SftpFileEntry(entry.name(), entry.path(), SftpFileEntry.Kind.SYMLINK, entry.size(), entry.modifiedTime(), entry.permissions());
        }
        var endpoint = new SftpEndpoint.Remote(
                new SshConnectionParameters("fixture.test", 22, "user", new SshAuthentication.Password(new char[0])));
        var preview = new SftpTextPreview(ignored -> new SftpFileSystem.Local());

        var result = preview.read(new SftpLocation(endpoint, entry.path()), entry, () -> true);

        assertThat(result.text()).isEqualTo(fixture.text());
        assertThat(result.reason()).isEqualTo(fixture.reason());
    }

    private static Stream<Case> cases() {
        var full = "x".repeat(262144);
        return Stream.of(new Case(new byte[0], "", null, false),
                new Case("\uFEFFconfig".getBytes(StandardCharsets.UTF_8), "config", null, false),
                new Case(full.getBytes(StandardCharsets.UTF_8), full, null, false),
                new Case((full + "x").getBytes(StandardCharsets.UTF_8), null, FILE_TOO_LARGE, false),
                new Case(new byte[]{(byte) 0xC0}, null, BINARY_FILE, false),
                new Case(new byte[]{'x'}, null, LINK_OR_SPECIAL, true));
    }

    private record Case(byte[] bytes, String text, SftpCopyPlan.Reason reason, boolean symlink) {}
}
