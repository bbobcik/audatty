package cz.auderis.audatty.app.snippets;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
    @CsvSource(nullValues = "UNSET", textBlock = """
            # expression,         value,            rendered
            @@{cmd@R}@@,          apt-get install,  apt-get install
            @@{cmd@R}@@,          '',               ''
            @@{cmd@R?}@@,         '',               ''
            @@{cmd@R:?}@@,        apt-get install,  apt-get install
            @@{cmd@R:-ls -l}@@,   UNSET,            ls -l
            @@{cmd@R:-ls -l}@@,   '',               ls -l
            @@{cmd@R-ls -l}@@,    UNSET,            ls -l
            @@{cmd@R-ls -l}@@,    '',               ''
            @@{cmd@R-}@@,         UNSET,            ''
            @@{cmd@R}@@,          ~/logs/*.log,     ~/logs/*.log
            @@{cmd@R}@@,          @@{other}@@,      @@{other}@@
            \\@@{cmd@R}@@,        ls,               @@{cmd@R}@@
            @@{cmd:-a@R}@@,       UNSET,            '''a@R'''
            """)
    void insertsRawValuesWithoutQuotes(String expression, String value, String rendered) throws Exception {
        Map<String, String> values = value == null ? Map.of() : Map.of("cmd", value, "other", "expanded");

        for (var shell : SnippetShell.values()) {
            assertThat(SnippetExpressions.render(expression, null, shell, values, Set.of(), Map.of())).isEqualTo(rendered);
        }
    }

    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void leavesShellSyntaxInARawValueUntouched(SnippetShell shell) throws Exception {
        String value = "printf '%s' \"$(id)\"; true";

        assertThat(SnippetExpressions.render("sudo @@{cmd@R}@@ # @@{cmd}@@", null, shell, Map.of("cmd", value), Set.of(), Map.of()))
                .isEqualTo("sudo " + value + " # " + shell.quote(value));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "UNSET", textBlock = """
            # expression,                   value,          reason
            @@{cmd@R}@@,                    UNSET,          REQUIRED_SNIPPET_VARIABLE
            @@{cmd@R?}@@,                   UNSET,          REQUIRED_SNIPPET_VARIABLE
            @@{cmd@R:?}@@,                  UNSET,          REQUIRED_SNIPPET_VARIABLE
            @@{cmd@R:?}@@,                  '',             REQUIRED_SNIPPET_VARIABLE
            @@{audatty_host@R}@@,           private-value,  RAW_BUILT_IN_VARIABLE
            @@{audatty_host@R:-fallback}@@, private-value,  RAW_BUILT_IN_VARIABLE
            @@{audatty_host@R}@@,           UNSET,          RAW_BUILT_IN_VARIABLE
            @@{cmd@R@U}@@,                  private-value,  INVALID_SNIPPET_EXPRESSION
            @@{cmd@R@U}@@,                  UNSET,          INVALID_SNIPPET_EXPRESSION
            @@{cmd@Q@R}@@,                  private-value,  INVALID_SNIPPET_EXPRESSION
            @@{cmd@Rx}@@,                   private-value,  INVALID_SNIPPET_EXPRESSION
            """)
    void refusesRawValuesThatAreMissingProtectedOrMalformed(String expression, String value, String reason) {
        Map<String, String> values = value == null ? Map.of() : Map.of("cmd", value, "audatty_host", value);

        assertThatThrownBy(() -> SnippetExpressions.render(expression, null, SnippetShell.BASH, values,
                Set.of("audatty_host"), Map.of()))
                .isInstanceOfSatisfying(SnippetFailure.class, failure -> assertThat(failure.reason()).isEqualTo(reason))
                .hasMessageNotContaining("private-value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"@@{unset:?}@@","@@{audatty_typo}@@", "@@{unset@E}@@", "@@{unset-@@{x}@@", "\\@@{unset"})
    void reportsTheLineWithoutTheSourceText(String expression) {
        var path = java.nio.file.Path.of("example.sh");
        assertThatThrownBy(() -> SnippetExpressions.render("# header\n" + expression, path, SnippetShell.BASH,
                Map.of(), Set.of(), Map.of())).isInstanceOf(SnippetFailure.class)
                .hasMessageContaining("example.sh:2").hasMessageNotContaining(expression);
    }
}
