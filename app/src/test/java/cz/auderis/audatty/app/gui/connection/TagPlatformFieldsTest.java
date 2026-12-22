package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.PlatformCatalog.Platform;
import cz.auderis.audatty.settings.TagPlatform;
import javax.swing.JTextField;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static cz.auderis.audatty.test.SwingTestSupport.runOnEdtAndWait;
import static org.assertj.core.api.Assertions.assertThat;

class TagPlatformFieldsTest {
    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform, version, typed name, saved version, name
            UBUNTU,     24.04,   '',         24.04,         Ubuntu 24.04
            UBUNTU,     ' 24.04 ', '',       24.04,         Ubuntu 24.04
            RHEL,       '',      '',         NONE,          RHEL family
            DEBIAN,     99,      '',         99,            Debian 99
            DEBIAN,     12,      Web,        12,            Web
            ARCH,       '',      '',         NONE,          Arch
            """)
    void savesThePlatformAndSuggestsANameOnlyWhileNoneWasTyped(Platform platform, String version, String typed,
                                                             String savedVersion, String expectedName) {
        runOnEdtAndWait(() -> {
            var name = new JTextField();
            var fields = new TagPlatformFields(null, name);
            name.setText(typed);

            fields.select(platform);
            fields.version.setText(version);

            assertThat(fields.value()).isEqualTo(new TagPlatform(platform.id(), savedVersion));
            assertThat(name.getText()).isEqualTo(expectedName);
            assertThat(fields.problem()).isEmpty();
            assertThat(fields.version.isEnabled()).isEqualTo(platform != Platform.ARCH);
        });
    }

    @ParameterizedTest
    @CsvSource({"UBUNTU,24", "RHEL,tumbleweed", "ALPINE,3", "DEBIAN,12.5"})
    void refusesAVersionThatDoesNotSuitThePlatform(Platform platform, String version) {
        runOnEdtAndWait(() -> {
            var fields = new TagPlatformFields(null, new JTextField());
            fields.select(platform);

            fields.version.setText(version);

            assertThat(fields.problem()).hasValueSatisfying(message -> assertThat(message).contains(platform.label()));
        });
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            gentoo, 2.15
            debian, bookworm
            NONE,   9
            """)
    void keepsAnUnrecognizedPlatformUntilAnotherIsChosen(String id, String version) {
        runOnEdtAndWait(() -> {
            var stored = new TagPlatform(id, version);
            var name = new JTextField("Old servers");
            var fields = new TagPlatformFields(stored, null);

            assertThat(fields.value()).isEqualTo(stored);
            assertThat(fields.problem()).isEmpty();
            assertThat(fields.version.isEnabled()).isFalse();
            assertThat(fields.platform.getSelectedItem()).asString().startsWith("Unrecognized platform");

            fields.select(null);

            assertThat(fields.value()).isNull();
            assertThat(name.getText()).isEqualTo("Old servers");
        });
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            ubuntu, 24.04
            suse,   tumbleweed
            arch,   NONE
            NONE,   NONE
            """)
    void showsAStoredPlatformAndSavesItUnchanged(String id, String version) {
        runOnEdtAndWait(() -> {
            var stored = id == null ? null : new TagPlatform(id, version);

            assertThat(new TagPlatformFields(stored, null).value()).isEqualTo(stored);
        });
    }
}
