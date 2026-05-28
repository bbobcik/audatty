package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsJsonMapperTest {

    @Test
    void shouldRoundTripApplicationSettings() throws Exception {
        // Given
        ObjectMapper mapper = new SettingsJsonMapper().objectMapper();
        ApplicationSettings settings = ApplicationSettings.defaults()
                .withInputSequences(List.of(new InputSequence("seq-1", "List files", "ls -la\n")));

        // When
        String json = mapper.writeValueAsString(settings);
        ApplicationSettings restored = mapper.readValue(json, ApplicationSettings.class);

        // Then
        assertThat(restored).isEqualTo(settings);
    }
}
