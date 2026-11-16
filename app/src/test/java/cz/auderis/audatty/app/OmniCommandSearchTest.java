package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OmniCommandSearchTest {
    @Test
    void ranksExactPrefixSubstringAndSecondaryMatches() {
        var items = List.of(item("alpha", "BETA"), item("aBeta", ""), item("Beta-long", ""),
                item("beta", ""), item("Beta", ""), item("unrelated", ""));
        assertThat(OmniCommandDialog.match(items, " bEtA ")).extracting(OmniCommandDialog.Item::name)
                .containsExactly("beta", "Beta", "Beta-long", "aBeta", "alpha");
    }

    private static OmniCommandDialog.Item item(String name, String details) {
        return new OmniCommandDialog.Item(name, details, details, (_, _) -> {});
    }
}
