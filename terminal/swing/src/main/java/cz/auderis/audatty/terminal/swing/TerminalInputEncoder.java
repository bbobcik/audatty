package cz.auderis.audatty.terminal.swing;

import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Provides terminal input encoder behavior for Swing terminal code.
 */

public final class TerminalInputEncoder {

    /**
     * Handles the encode operation.
     */
    public Optional<byte[]> encode(KeyEvent event, boolean applicationCursorKeys) {
        return encode(event, applicationCursorKeys, false);
    }

    /**
     * Handles the encode operation.
     */
    public Optional<byte[]> encode(KeyEvent event, boolean applicationCursorKeys, boolean applicationKeypad) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            return encodeTyped(event);
        }
        if (event.getID() == KeyEvent.KEY_PRESSED) {
            return encodePressedKey(event.getKeyCode(), event.getModifiersEx(), applicationCursorKeys, applicationKeypad);
        }
        return Optional.empty();
    }

    /**
     * Coordinates the encode typed helper behavior for the surrounding workflow.
     */
    private Optional<byte[]> encodeTyped(KeyEvent event) {
        char character = event.getKeyChar();
        if (character == KeyEvent.CHAR_UNDEFINED) {
            return Optional.empty();
        }
        if (Character.isISOControl(character)) {
            return Optional.empty();
        }
        return Optional.of(String.valueOf(character)
                                 .getBytes(StandardCharsets.UTF_8));
    }

    public Optional<byte[]> encodePressedKey(
            int keyCode,
            int modifiersEx,
            boolean applicationCursorKeys,
            boolean applicationKeypad
    ) {
        Optional<byte[]> controlSequence = controlSequence(keyCode, modifiersEx);
        if (controlSequence.isPresent()) {
            return controlSequence;
        }
        Optional<byte[]> altSequence = altPrintableSequence(keyCode, modifiersEx);
        if (altSequence.isPresent()) {
            return altSequence;
        }
        Optional<String> modifiedFunctionSequence = modifiedFunctionSequence(keyCode, modifiersEx);
        if (modifiedFunctionSequence.isPresent()) {
            return bytes(modifiedFunctionSequence.orElseThrow());
        }
        Optional<String> modifiedEditingSequence = modifiedEditingSequence(keyCode, modifiersEx);
        if (modifiedEditingSequence.isPresent()) {
            return bytes(modifiedEditingSequence.orElseThrow());
        }
        Optional<String> modifiedSequence = modifiedCursorSequence(keyCode, modifiersEx, applicationCursorKeys);
        if (modifiedSequence.isPresent()) {
            return bytes(modifiedSequence.orElseThrow());
        }
        Optional<String> keypadSequence = keypadSequence(keyCode, applicationKeypad);
        if (keypadSequence.isPresent()) {
            return bytes(keypadSequence.orElseThrow());
        }
        return switch (keyCode) {
            case KeyEvent.VK_ENTER -> bytes("\r");
            case KeyEvent.VK_BACK_SPACE -> bytes("\u007F");
            case KeyEvent.VK_TAB -> bytes("\t");
            case KeyEvent.VK_ESCAPE -> bytes("\u001B");
            case KeyEvent.VK_DELETE -> bytes("\u001B[3~");
            case KeyEvent.VK_UP -> bytes(applicationCursorKeys ? "\u001BOA" : "\u001B[A");
            case KeyEvent.VK_DOWN -> bytes(applicationCursorKeys ? "\u001BOB" : "\u001B[B");
            case KeyEvent.VK_RIGHT -> bytes(applicationCursorKeys ? "\u001BOC" : "\u001B[C");
            case KeyEvent.VK_LEFT -> bytes(applicationCursorKeys ? "\u001BOD" : "\u001B[D");
            case KeyEvent.VK_HOME -> bytes("\u001B[H");
            case KeyEvent.VK_END -> bytes("\u001B[F");
            case KeyEvent.VK_PAGE_UP -> bytes("\u001B[5~");
            case KeyEvent.VK_PAGE_DOWN -> bytes("\u001B[6~");
            case KeyEvent.VK_F1 -> bytes("\u001BOP");
            case KeyEvent.VK_F2 -> bytes("\u001BOQ");
            case KeyEvent.VK_F3 -> bytes("\u001BOR");
            case KeyEvent.VK_F4 -> bytes("\u001BOS");
            case KeyEvent.VK_F5 -> bytes("\u001B[15~");
            case KeyEvent.VK_F6 -> bytes("\u001B[17~");
            case KeyEvent.VK_F7 -> bytes("\u001B[18~");
            case KeyEvent.VK_F8 -> bytes("\u001B[19~");
            case KeyEvent.VK_F9 -> bytes("\u001B[20~");
            case KeyEvent.VK_F10 -> bytes("\u001B[21~");
            case KeyEvent.VK_F11 -> bytes("\u001B[23~");
            case KeyEvent.VK_F12 -> bytes("\u001B[24~");
            default -> Optional.empty();
        };
    }

    /**
     * Coordinates the control sequence helper behavior for the surrounding workflow.
     */
    private Optional<byte[]> controlSequence(int keyCode, int modifiersEx) {
        if ((modifiersEx & KeyEvent.CTRL_DOWN_MASK) == 0) {
            return Optional.empty();
        }
        if ((modifiersEx & (KeyEvent.ALT_DOWN_MASK | KeyEvent.META_DOWN_MASK)) != 0) {
            return Optional.empty();
        }
        int value = switch (keyCode) {
            case KeyEvent.VK_A, KeyEvent.VK_B, KeyEvent.VK_C, KeyEvent.VK_D, KeyEvent.VK_E,
                 KeyEvent.VK_F, KeyEvent.VK_G, KeyEvent.VK_H, KeyEvent.VK_I, KeyEvent.VK_J,
                 KeyEvent.VK_K, KeyEvent.VK_L, KeyEvent.VK_M, KeyEvent.VK_N, KeyEvent.VK_O,
                 KeyEvent.VK_P, KeyEvent.VK_Q, KeyEvent.VK_R, KeyEvent.VK_S, KeyEvent.VK_T,
                 KeyEvent.VK_U, KeyEvent.VK_V, KeyEvent.VK_W, KeyEvent.VK_X, KeyEvent.VK_Y,
                 KeyEvent.VK_Z -> keyCode - KeyEvent.VK_A + 1;
            case KeyEvent.VK_OPEN_BRACKET -> 0x1B;
            case KeyEvent.VK_BACK_SLASH -> 0x1C;
            case KeyEvent.VK_CLOSE_BRACKET -> 0x1D;
            case KeyEvent.VK_6 -> 0x1E;
            case KeyEvent.VK_MINUS -> 0x1F;
            case KeyEvent.VK_SPACE -> 0x00;
            default -> -1;
        };
        return value < 0 ? Optional.empty() : Optional.of(new byte[] { (byte) value });
    }

    /**
     * Coordinates the alt printable sequence helper behavior for the surrounding workflow.
     */
    private Optional<byte[]> altPrintableSequence(int keyCode, int modifiersEx) {
        if ((modifiersEx & KeyEvent.ALT_DOWN_MASK) == 0) {
            return Optional.empty();
        }
        if ((modifiersEx & (KeyEvent.CTRL_DOWN_MASK | KeyEvent.META_DOWN_MASK)) != 0) {
            return Optional.empty();
        }
        String value = switch (keyCode) {
            case KeyEvent.VK_0 -> "0";
            case KeyEvent.VK_1 -> "1";
            case KeyEvent.VK_2 -> "2";
            case KeyEvent.VK_3 -> "3";
            case KeyEvent.VK_4 -> "4";
            case KeyEvent.VK_5 -> "5";
            case KeyEvent.VK_6 -> "6";
            case KeyEvent.VK_7 -> "7";
            case KeyEvent.VK_8 -> "8";
            case KeyEvent.VK_9 -> "9";
            case KeyEvent.VK_A, KeyEvent.VK_B, KeyEvent.VK_C, KeyEvent.VK_D, KeyEvent.VK_E,
                 KeyEvent.VK_F, KeyEvent.VK_G, KeyEvent.VK_H, KeyEvent.VK_I, KeyEvent.VK_J,
                 KeyEvent.VK_K, KeyEvent.VK_L, KeyEvent.VK_M, KeyEvent.VK_N, KeyEvent.VK_O,
                 KeyEvent.VK_P, KeyEvent.VK_Q, KeyEvent.VK_R, KeyEvent.VK_S, KeyEvent.VK_T,
                 KeyEvent.VK_U, KeyEvent.VK_V, KeyEvent.VK_W, KeyEvent.VK_X, KeyEvent.VK_Y,
                 KeyEvent.VK_Z -> String.valueOf((char) ('a' + keyCode - KeyEvent.VK_A));
            default -> null;
        };
        return value == null ? Optional.empty() : bytes("\u001B" + value);
    }

    /**
     * Coordinates the modified function sequence helper behavior for the surrounding workflow.
     */
    private Optional<String> modifiedFunctionSequence(int keyCode, int modifiersEx) {
        int modifier = xtermModifier(modifiersEx);
        if (modifier == 1) {
            return Optional.empty();
        }
        String parameter = switch (keyCode) {
            case KeyEvent.VK_F1 -> "1";
            case KeyEvent.VK_F2 -> "1";
            case KeyEvent.VK_F3 -> "1";
            case KeyEvent.VK_F4 -> "1";
            case KeyEvent.VK_F5 -> "15";
            case KeyEvent.VK_F6 -> "17";
            case KeyEvent.VK_F7 -> "18";
            case KeyEvent.VK_F8 -> "19";
            case KeyEvent.VK_F9 -> "20";
            case KeyEvent.VK_F10 -> "21";
            case KeyEvent.VK_F11 -> "23";
            case KeyEvent.VK_F12 -> "24";
            default -> null;
        };
        if (parameter == null) {
            return Optional.empty();
        }
        String finalByte = switch (keyCode) {
            case KeyEvent.VK_F1 -> "P";
            case KeyEvent.VK_F2 -> "Q";
            case KeyEvent.VK_F3 -> "R";
            case KeyEvent.VK_F4 -> "S";
            default -> "~";
        };
        return Optional.of("\u001B[" + parameter + ';' + modifier + finalByte);
    }

    private static Optional<byte[]> bytes(String value) {
        return Optional.of(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the modified editing sequence helper behavior for the surrounding workflow.
     */
    private Optional<String> modifiedEditingSequence(int keyCode, int modifiersEx) {
        String parameter = switch (keyCode) {
            case KeyEvent.VK_INSERT -> "2";
            case KeyEvent.VK_DELETE -> "3";
            case KeyEvent.VK_PAGE_UP -> "5";
            case KeyEvent.VK_PAGE_DOWN -> "6";
            default -> null;
        };
        if (parameter == null) {
            return Optional.empty();
        }
        int modifier = xtermModifier(modifiersEx);
        return modifier == 1 ? Optional.empty() : Optional.of("\u001B[" + parameter + ';' + modifier + '~');
    }

    /**
     * Coordinates the modified cursor sequence helper behavior for the surrounding workflow.
     */
    private Optional<String> modifiedCursorSequence(int keyCode, int modifiersEx, boolean applicationCursorKeys) {
        if (modifiersEx == 0) {
            return Optional.empty();
        }
        String finalByte = switch (keyCode) {
            case KeyEvent.VK_UP -> "A";
            case KeyEvent.VK_DOWN -> "B";
            case KeyEvent.VK_RIGHT -> "C";
            case KeyEvent.VK_LEFT -> "D";
            case KeyEvent.VK_HOME -> "H";
            case KeyEvent.VK_END -> "F";
            default -> null;
        };
        if (finalByte == null) {
            return Optional.empty();
        }
        int modifier = xtermModifier(modifiersEx);
        return modifier == 1 ? Optional.empty() : Optional.of("\u001B[1;" + modifier + finalByte);
    }

    /**
     * Coordinates the keypad sequence helper behavior for the surrounding workflow.
     */
    private Optional<String> keypadSequence(int keyCode, boolean applicationKeypad) {
        if (!applicationKeypad) {
            return Optional.empty();
        }
        String suffix = switch (keyCode) {
            case KeyEvent.VK_NUMPAD0 -> "p";
            case KeyEvent.VK_NUMPAD1 -> "q";
            case KeyEvent.VK_NUMPAD2 -> "r";
            case KeyEvent.VK_NUMPAD3 -> "s";
            case KeyEvent.VK_NUMPAD4 -> "t";
            case KeyEvent.VK_NUMPAD5 -> "u";
            case KeyEvent.VK_NUMPAD6 -> "v";
            case KeyEvent.VK_NUMPAD7 -> "w";
            case KeyEvent.VK_NUMPAD8 -> "x";
            case KeyEvent.VK_NUMPAD9 -> "y";
            case KeyEvent.VK_DECIMAL -> "n";
            case KeyEvent.VK_DIVIDE -> "o";
            case KeyEvent.VK_MULTIPLY -> "j";
            case KeyEvent.VK_SUBTRACT -> "m";
            case KeyEvent.VK_ADD -> "k";
            default -> null;
        };
        return suffix == null ? Optional.empty() : Optional.of("\u001BO" + suffix);
    }

    /**
     * Coordinates the xterm modifier helper behavior for the surrounding workflow.
     */
    private int xtermModifier(int modifiersEx) {
        int result = 1;
        if ((modifiersEx & KeyEvent.SHIFT_DOWN_MASK) != 0) {
            result += 1;
        }
        if ((modifiersEx & KeyEvent.ALT_DOWN_MASK) != 0) {
            result += 2;
        }
        if ((modifiersEx & KeyEvent.CTRL_DOWN_MASK) != 0) {
            result += 4;
        }
        return result;
    }

    /**
     * Handles the encode pressed key operation.
     */
    public Optional<byte[]> encodePressedKey(int keyCode, int modifiersEx, boolean applicationCursorKeys) {
        return encodePressedKey(keyCode, modifiersEx, applicationCursorKeys, false);
    }

    /**
     * Handles the encode operation.
     */
    public Optional<byte[]> encode(KeyEvent event) {
        return encode(event, false, false);
    }

    /**
     * Handles the encode paste operation.
     */
    public byte[] encodePaste(String text) {
        return encodePaste(text, false);
    }

    /**
     * Handles the encode paste operation.
     */
    public byte[] encodePaste(String text, boolean bracketedPaste) {
        String value = bracketedPaste ? "\u001B[200~" + text + "\u001B[201~" : text;
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
