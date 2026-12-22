package cz.auderis.audatty.settings.inventory;

import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.InventoryFacet.Environment;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class SavedProfileExportTest {
    @TempDir
    Path directory;

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Gateway      | gateway.example.test | 22    | operator      | true  | PRODUCTION  | operator
            Gateway      | gateway.example.test | 22    | operator      | false | TEST        | ''
            Účetní "db"  | fe80::1%zone         | 65535 | DOMAIN\\admin | true  | DEVELOPMENT | DOMAIN\\admin
            Gateway      | 192.0.2.1            | 1     | ''            | true  | UNSPECIFIED | ''
            """)
    void readsBackTheWrittenProfile(String name, String host, int port, String username, boolean accounts,
                                    Environment mark, String account) throws IOException {
        var export = SavedProfileExport.of(group(profile("id", name, host, port, username)), Set.of("id"), accounts, _ -> mark);
        var file = directory.resolve("inventory.json");

        new FileInventoryWriter().write(file, export);

        var profiles = new FileInventoryReader().read(file, Instant.EPOCH).profiles();
        assertThat(profiles).isEqualTo(export.profiles());
        var profile = profiles.getFirst();
        assertThat(List.of(profile.id(), profile.name(), profile.host(), profile.account())).containsExactly("id", name, host, account);
        assertThat(profile.port()).isEqualTo(port);
        assertThat(profile.facets().get("inventory.environment"))
                .isEqualTo(mark == Environment.UNSPECIFIED ? null : List.of(mark.name()));
    }

    @ParameterizedTest
    @EnumSource(SavedServerAuthentication.class)
    void writesNoAuthenticationCommandOrTitle(SavedServerAuthentication authentication) throws IOException {
        var saved = new SavedServerProfile("id", "Gateway", "gateway.example.test", 22, "operator", authentication,
                "/keys/secret-key-file", "export TOKEN=secret-command", "secret-title",
                InheritableTerminalPreferences.empty(), null, null, null, null);
        var file = directory.resolve("inventory.json");

        new FileInventoryWriter().write(file, SavedProfileExport.of(group(saved), Set.of("id"), true, _ -> Environment.TEST));

        assertThat(Files.readString(file)).doesNotContain("secret", "keys", authentication.name());
    }

    @ParameterizedTest
    @CsvSource({"root, 1", "child, 1", "root child, 2", "missing, 0"})
    void writesOnlyTickedProfilesFromAnyDepth(String ticked, int expected) throws IOException {
        var child = new ConnectionGroup("child-group", "Child", InheritableTerminalPreferences.empty(), List.of(),
                List.of(profile("child", "Child", "child.example.test", 22, "")));
        var root = new ConnectionGroup("root-group", "Root", InheritableTerminalPreferences.empty(), List.of(child),
                List.of(profile("root", "Root", "root.example.test", 22, "")));
        var file = directory.resolve("inventory.json");

        new FileInventoryWriter().write(file,
                SavedProfileExport.of(root, Set.of(ticked.split(" ")), true, _ -> Environment.UNSPECIFIED));

        assertThat(new FileInventoryReader().read(file, Instant.EPOCH).profiles()).hasSize(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            [::1]             | operator
            two words         | operator
            gateway.example   | two words
            """)
    void refusesProfilesTheFormatCannotHoldAndKeepsTheFile(String host, String username) throws IOException {
        var export = SavedProfileExport.of(group(profile("id", "Gateway", host, 22, username)), Set.of("id"), true,
                _ -> Environment.UNSPECIFIED);
        var file = Files.writeString(directory.resolve("inventory.json"), "previous");

        assertThat(export.rejected()).containsExactly("Gateway");
        assertFails(file, export, FileInventoryException.Reason.EXPORT_INVALID_PROFILE);
        assertThat(file).hasContent("previous");
    }

    @ParameterizedTest
    @CsvSource({
            "2,     0,   EXPORT_DUPLICATE_ID",
            "10001, 1,   EXPORT_TOO_MANY_ROWS",
            "10000, 500, EXPORT_TOO_LARGE"
    })
    void refusesDocumentsTheReaderWouldReject(int count, int nameLength, FileInventoryException.Reason reason) {
        var profiles = new ArrayList<FileInventoryProfile>();
        IntStream.range(0, count).forEach(index -> profiles.add(new FileInventoryProfile(
                nameLength == 0 ? "same" : "id-" + index, "n".repeat(Math.max(nameLength, 1)), "example.test", 22, "",
                java.util.Map.of(), Set.of())));
        var file = directory.resolve("inventory.json");

        assertFails(file, new SavedProfileExport(profiles, List.of()), reason);
        assertThat(file).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing/inventory.json", "."})
    void reportsUnwritableDestinationsWithoutLeavingStagedFiles(String destination) throws IOException {
        var export = SavedProfileExport.of(group(profile("id", "Gateway", "example.test", 22, "")), Set.of("id"), true,
                _ -> Environment.UNSPECIFIED);
        var folder = Files.createDirectory(directory.resolve("folder"));

        assertFails(folder.resolve(destination), export, FileInventoryException.Reason.EXPORT_WRITE_FAILED);
        assertThat(folder).isEmptyDirectory();
    }

    private static void assertFails(Path file, SavedProfileExport export, FileInventoryException.Reason reason) {
        assertThatExceptionOfType(FileInventoryException.class)
                .isThrownBy(() -> new FileInventoryWriter().write(file, export))
                .satisfies(failure -> assertThat(failure.reason()).isEqualTo(reason));
    }

    private static SavedServerProfile profile(String id, String name, String host, int port, String username) {
        return new SavedServerProfile(id, name, host, port, username, SavedServerAuthentication.PASSWORD, "", "",
                InheritableTerminalPreferences.empty());
    }

    private static ConnectionGroup group(SavedServerProfile profile) {
        return new ConnectionGroup("root", "Root", InheritableTerminalPreferences.empty(), List.of(), List.of(profile));
    }
}
