package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import cz.auderis.audatty.settings.ScopedSnippetVariables;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.TagPlatform;
import java.awt.Component;
import java.awt.Container;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.swing.JTable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static cz.auderis.audatty.test.SwingTestSupport.runOnEdtAndWait;
import static org.assertj.core.api.Assertions.assertThat;

class SnippetVariablesDesktopEditorTest {
    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # platform, own ssh unit, source of ssh unit
            debian,     NONE,         Platform · Debian 12
            debian,     custom,       Tag · Servers
            NONE,       custom,       Tag · Servers
            """)
    void listsThePlatformValuesThatATagDoesNotSetItself(String platform, String own, String source) {
        var tag = new TagDefinition("tag", "Servers", null, null,
                platform == null ? null : new TagPlatform(platform, "12"));
        var settings = ApplicationSettings.defaults();
        var tree = settings.configurationTree().withOrganization(OrganizationSettings.empty().withTag(tag));
        if (own != null) tree = DesktopSnippetVariables.edit(tree, Scope.tag("tag"), Map.of("platform_ssh_unit", own));
        var current = settings.withConfigurationTree(tree);

        runOnEdtAndWait(() -> {
            var panel = SnippetVariablesDesktopEditor.view(() -> current, Scope.tag("tag"), "Tag · Servers", null,
                    () -> true, false, (owner, base, updated) -> true, (owner, operation, reason, recovery) -> {});
            var table = table(panel);

            var rows = IntStream.range(0, table.getRowCount()).mapToObj(row -> List.of(table.getValueAt(row, 0),
                    table.getValueAt(row, 1), table.getValueAt(row, 2))).toList();

            assertThat(table.getColumnName(2)).isEqualTo("Source");
            assertThat(rows).contains(List.of("platform_ssh_unit", own == null ? "ssh" : own, source));
            assertThat(rows).filteredOn(row -> row.get(0).equals("platform_ssh_unit")).hasSize(1);
            assertThat(rows).extracting(row -> row.get(0)).isSortedAccordingTo((a, b) -> ((String) a).compareTo((String) b));
            assertThat(rows.size() > 1).isEqualTo(platform != null);
        });
    }

    private static JTable table(Component component) {
        return all(component).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
    }

    private static Stream<Component> all(Component component) {
        return Stream.concat(Stream.of(component), component instanceof Container container
                ? Arrays.stream(container.getComponents()).flatMap(SnippetVariablesDesktopEditorTest::all) : Stream.empty());
    }
}
