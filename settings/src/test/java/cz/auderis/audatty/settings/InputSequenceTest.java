package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides input sequence test behavior for persisted settings code.
 */

class InputSequenceTest {

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldRejectBlankNames(String name) {
        assertThatThrownBy(() -> new InputSequence("id", name, "text"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @Test
    void shouldDefaultNullTextToEmptyText() {
        assertThat(new InputSequence("id", "Name", null).text()).isEmpty();
    }

    @Test
    void shouldGenerateMissingId() {
        assertThat(new InputSequence("", "Name", "text").id()).isNotBlank();
    }

}
