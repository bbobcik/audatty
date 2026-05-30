package cz.auderis.audatty.terminal.sim;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Provides terminal scenario text decoder behavior for terminal simulation code.
 */

public final class TerminalScenarioTextDecoder {

    /**
     * Handles the decode operation.
     */
    public byte[] decode(String text) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character != '\\' || index == text.length() - 1) {
                writeUtf8(result, character);
                continue;
            }
            char escaped = text.charAt(++index);
            switch (escaped) {
                case 'e', 'E' -> result.write(0x1B);
                case 'n' -> result.write('\n');
                case 'r' -> result.write('\r');
                case 't' -> result.write('\t');
                case '\\' -> result.write('\\');
                case 'x' -> {
                    if (index + 2 >= text.length()) {
                        throw new IllegalArgumentException("Incomplete hex escape");
                    }
                    String hex = text.substring(index + 1, index + 3);
                    result.write(Integer.parseInt(hex, 16));
                    index += 2;
                }
                default -> {
                    result.write('\\');
                    writeUtf8(result, escaped);
                }
            }
        }
        return result.toByteArray();
    }

    private void writeUtf8(ByteArrayOutputStream result, char character) {
        result.writeBytes(String.valueOf(character)
                                .getBytes(StandardCharsets.UTF_8));
    }
}
