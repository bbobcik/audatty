package cz.auderis.audatty.app.snippets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetExpressionsTest {
    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void rendersOnePass(SnippetShell shell) throws Exception {
        var values = Map.of("LABEL", "two words", "RAW", "@@{LABEL}@@", "EMPTY", "");
        assertThat(SnippetExpressions.render("\\@@{LABEL@U}@@ @@{LABEL@U}@@ @@{RAW}@@ @@{EMPTY:-x}@@ @@{EMPTY-x}@@",
                null, shell, values, Set.of(), Map.of())).isEqualTo("@@{LABEL@U}@@ 'TWO WORDS' '@@{LABEL}@@' 'x' ''");
        assertThat(SnippetExpressions.render("@@{LABEL@Q}@@", null, shell, values, Set.of(), Map.of()))
                .isEqualTo(shell.quote("'two words'"));
        assertThatThrownBy(() -> SnippetExpressions.render("@@{missing?}@@", null, shell, values, Set.of(), Map.of()))
                .isInstanceOf(SnippetFailure.class).hasMessageContaining("missing");
    }

    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void handlesMissingEmptyAndUnicodeTransformations(SnippetShell shell) throws Exception {
        String source = "@@{label@u}@@ @@{label@L}@@ @@{missing@Q}@@ @@{empty@Q}@@ \\\\@@{label}@@ @@{missing-default}@@";
        assertThat(SnippetExpressions.render(source, null, shell, Map.of("label", "éTEST", "empty", ""), Set.of(), Map.of()))
                .isEqualTo("'ÉTEST' 'étest' '' " + shell.quote("''") + " \\@@{label}@@ 'default'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"@@{unset:?}@@", "@@{audatty_typo}@@", "@@{unset@E}@@", "@@{unset-@@{x}@@", "\\@@{unset"})
    void reportsTheLineWithoutTheSourceText(String expression) {
        var path = java.nio.file.Path.of("example.sh");
        assertThatThrownBy(() -> SnippetExpressions.render("# header\n" + expression, path, SnippetShell.BASH,
                Map.of(), Set.of(), Map.of())).isInstanceOf(SnippetFailure.class)
                .hasMessageContaining("example.sh:2").hasMessageNotContaining(expression);
    }
}
