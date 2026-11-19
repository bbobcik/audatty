package cz.auderis.audatty.app.snippets;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.assertj.core.api.Assertions.*;

class SnippetLegacyCatalogTest {
    @ParameterizedTest
    @EnumSource(value = SnippetShell.class, names = {"BASH", "ZSH", "FISH"})
    void recognizesTheShippedIntegrationSourceForEachShell(SnippetShell shell) throws Exception {
        var signature = SnippetLegacyCatalog.signatures().stream()
                .filter(s -> s.shell() == shell && s.id().equals("shell-integration")).findFirst().orElseThrow();
        assertThat(signature.digest()).matches("[0-9a-f]{64}");
        assertThat(signature.body()).contains("audatty");
    }
}
