package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProcedureParametersTest {
    @ParameterizedTest
    @CsvSource(value = {
            "text, a b, VALID",
            "word, a-b, VALID",
            "word, left right, INVALID",
            "integer, -33, VALID",
            "integer, 2.5, INVALID"
    })
    void rejectsValuesThatDoNotMatchTheDeclaredType(String type, String value, String outcome) {
        var result = ProcedureParameters.expand("echo ${" + type + ":argument}", Map.of("argument", value));
        assertThat(result.isPresent()).isEqualTo(outcome.equals("VALID"));
        if (outcome.equals("VALID")) {
            assertThat(result.orElseThrow()).isEqualTo("echo " + (type.equals("text") ? "'" + value + "'" : value));
        }
    }
}
