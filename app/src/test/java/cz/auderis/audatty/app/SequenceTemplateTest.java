package cz.auderis.audatty.app;

import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.TagPlatform;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SequenceTemplateTest {
    private static final Set<String> BUILT_INS = Set.of("audatty_host", "audatty_environment");

    private static Map<String, String> debian() {
        var values = new HashMap<>(PlatformCatalog.values(new TagPlatform("debian", "12")));
        values.put("audatty_host", "gateway");
        values.put("mine", "${word:x}");
        values.put("spaced", "a'b c");
        return values;
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '"', textBlock = """
            "systemctl status @@{platform_ssh_unit}@@";             "systemctl status 'ssh'"
            "sudo @@{platform_pkg_install@R:?}@@ ${word:package}";  "sudo apt-get install nginx"
            "@@{missing:-text}@@ @@{missing-text}@@";               "'text' 'text'"
            "@@{missing:-text@R}@@ @@{missing@R-}@@.";              "'text@R' ."
            "@@{platform_id@U}@@ @@{audatty_host}@@";               "'DEBIAN' 'gateway'"
            "echo @@{spaced}@@";                                    "echo 'a'""'""'b c'"
            "echo ${text:value}";                                   "echo '@@{platform_id}@@'"
            "echo @@{mine}@@";                                      "echo '${word:x}'"
            "echo @@{missing:-${word:x}}@@";                        "echo '${word:x}'"
            "echo \\@@{platform_id}@@";                             "echo @@{platform_id}@@"
            "grep \\@@{";                                           "grep @@{"
            "printf %s ${word:package} $HOME @@ ${other} \\n";      "printf %s nginx $HOME @@ ${other} \\n"
            """)
    void replacesExpressionsAndParametersInOnePass(String text, String expected) throws Exception {
        var template = SequenceTemplate.parse(text);
        var typed = Map.of("package", "nginx", "value", "@@{platform_id}@@");

        assertThat(template.expand(typed, debian(), BUILT_INS)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"@@{missing}@@, missing", "@@{missing@U}@@, missing", "@@{missing@R}@@, missing",
            "@@{missing?}@@, missing", "@@{missing:?}@@, missing", "@@{missing@Q}@@, missing",
            "@@{audatty_environment}@@, audatty_environment"})
    void stopsOnAVariableWithoutAValueAndNamesIt(String text, String name) {
        var template = SequenceTemplate.parse("echo " + text + " ${word:asked}");

        assertThatThrownBy(() -> template.checkVariables(debian(), BUILT_INS))
                .isInstanceOfSatisfying(SnippetFailure.class,
                        failure -> assertThat(failure.reason()).isEqualTo("SEQUENCE_VARIABLE_UNSET"))
                .hasMessageContaining(name).hasMessageContaining("default");
    }

    @ParameterizedTest
    @CsvSource({"@@{audatty_shell}@@, INVALID_SNIPPET_EXPRESSION, audatty_shell",
            "@@{audatty_host@R}@@, RAW_BUILT_IN_VARIABLE, audatty_host",
            "@@{platform_id, INVALID_SNIPPET_EXPRESSION, }@@",
            "@@{1x}@@, INVALID_SNIPPET_EXPRESSION, variable name"})
    void rejectsWhatASequenceCannotExpand(String text, String reason, String mentioned) {
        var template = SequenceTemplate.parse(text);

        assertThatThrownBy(() -> template.checkVariables(debian(), BUILT_INS))
                .isInstanceOfSatisfying(SnippetFailure.class,
                        failure -> assertThat(failure.reason()).isEqualTo(reason))
                .hasMessageContaining(mentioned);
    }

    @ParameterizedTest
    @CsvSource({"${text:a} ${word:b} ${text:a}, 'a,b', false", "@@{x:-${word:y}}@@, '', true", "\\@@{x}@@, '', false",
            "plain, '', false"})
    void asksOnlyForParametersOutsideExpressions(String text, String names, boolean expressions) {
        var template = SequenceTemplate.parse(text);

        assertThat(template.parameters()).extracting(ProcedureParameters.Parameter::name)
                .containsExactly(names.isEmpty() ? new String[0] : names.split(","));
        assertThat(template.hasExpressions()).isEqualTo(expressions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"parameters", "types", "length"})
    void keepsTheLimitsOfAProcedure(String limit) {
        String text = switch (limit) {
            case "parameters" -> IntStream.range(0, 17).mapToObj(i -> "${text:p" + i + "}").collect(Collectors.joining());
            case "types" -> "${text:a}${word:a}";
            default -> "x".repeat(16_385);
        };

        assertThatThrownBy(() -> SequenceTemplate.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }
}
