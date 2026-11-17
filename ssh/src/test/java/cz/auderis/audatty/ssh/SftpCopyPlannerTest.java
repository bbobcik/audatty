package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SftpCopyPlannerTest {
    @TempDir Path root;

    @Test
    void sharedFingerprintMatchesStreamedDigest() throws Exception {
        byte[] bytes = "abc".getBytes(StandardCharsets.UTF_8);
        String expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        var digest = SftpContentFingerprint.newDigest();
        digest.update(bytes);
        assertThat(HexFormat.of().formatHex(digest.digest())).isEqualTo(expected);
        assertThat(SftpContentFingerprint.sha256(bytes)).isEqualTo(expected);
        Path large = Files.write(root.resolve("large"), new byte[262146]);
        try (var filesystem = new SftpFileSystem.Local()) {
            assertThat(SftpContentFingerprint.readLimited(filesystem, large.toString())).hasSize(262145);
        }
    }

    @Test
    void plansNestedAndEmptyDirectoriesAndPreservesDestinationOnlyEntries() throws Exception {
        Path source = Files.createDirectory(root.resolve("source")).toRealPath();
        Path destination = Files.createDirectory(root.resolve("destination")).toRealPath();
        Files.createDirectories(source.resolve("config/empty"));
        Files.writeString(source.resolve("config/app.ini"), "new");
        Files.createDirectories(destination.resolve("config"));
        Files.writeString(destination.resolve("config/app.ini"), "old");
        Files.writeString(destination.resolve("config/only-there.ini"), "leave");
        var planner = new SftpCopyPlanner(ignored -> new SftpFileSystem.Local());
        var listing = SftpLocalListing.read(local(source));
        var plan = planner.prepareCopy(local(source), listing.entries(), local(destination));
        assertThat(plan.items()).extracting(SftpCopyPlan.Item::relativePath)
                .containsExactly("config", "config/empty", "config/app.ini");
        assertThat(plan.items().getFirst().disposition()).isEqualTo(SftpCopyPlan.Disposition.MERGE_DIRECTORY);
        var compare = planner.compareCopyItem(plan, plan.items().getLast().id());
        assertThat(compare.sourceText()).isEqualTo("new");
        assertThat(compare.destinationText()).isEqualTo("old");
        assertThat(Files.readString(destination.resolve("config/only-there.ini"))).isEqualTo("leave");
    }

    @ParameterizedTest
    @ValueSource(strings = {"binary", "oversized"})
    void boundsComparisonAndIdentifiesUnreadableOrBinaryFiles(String scenario) throws Exception {
        Path source = Files.createDirectory(root.resolve("source")).toRealPath();
        Path destination = Files.createDirectory(root.resolve("destination")).toRealPath();
        Files.write(source.resolve("conf"), scenario.equals("binary") ? new byte[] {0, 1} : new byte[262145]);
        Files.writeString(destination.resolve("conf"), "old");
        var planner = new SftpCopyPlanner(ignored -> new SftpFileSystem.Local());
        var plan = planner.prepareCopy(local(source), SftpLocalListing.read(local(source)).entries(), local(destination));
        var compare = planner.compareCopyItem(plan, plan.items().getFirst().id());
        assertThat(compare.sourceText()).isNull();
        assertThat(compare.reason()).isEqualTo(scenario.equals("binary")
                ? SftpCopyPlan.Reason.BINARY_FILE : SftpCopyPlan.Reason.FILE_TOO_LARGE);
    }

    private static SftpLocation local(Path path) {
        return new SftpLocation(new SftpEndpoint.Local(), path.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"..\\outside", "folder\\file", "file:stream"})
    void rejectsRemoteLeavesThatCanResolveToAWindowsPathOrStream(String name) {
        assertThatThrownBy(() -> SftpFileSystem.checkLeaf(name)).isInstanceOf(java.io.IOException.class);
    }
}
