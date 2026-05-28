package cz.auderis.audatty.terminal.swing;

import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

public final class TerminalInputEncoder {

    public Optional<byte[]> encode(KeyEvent event, boolean applicationCursorKeys) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            return encodeTyped(event);
        }
        if (event.getID() == KeyEvent.KEY_PRESSED) {
            return encodePressedKey(event.getKeyCode(), event.getModifiersEx(), applicationCursorKeys);
        }
        return Optional.empty();
    }

    public Optional<byte[]> encodePressedKey(int keyCode, int modifiersEx, boolean applicationCursorKeys) {
        Optional<String> modifiedSequence = modifiedCursorSequence(keyCode, modifiersEx, applicationCursorKeys);
        if (modifiedSequence.isPresent()) {
            return bytes(modifiedSequence.orElseThrow());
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

    public Optional<byte[]> encode(KeyEvent event) {
        return encode(event, false);
    }

    public byte[] encodePaste(String text, boolean bracketedPaste) {
        String value = bracketedPaste ? "\u001B[200~" + text + "\u001B[201~" : text;
        return value.getBytes(StandardCharsets.UTF_8);
    }

    public byte[] encodePaste(String text) {
        return encodePaste(text, false);
    }

    private Optional<byte[]> encodeTyped(KeyEvent event) {
        char character = event.getKeyChar();
        if (character == KeyEvent.CHAR_UNDEFINED || Character.isISOControl(character)) {
            return Optional.empty();
        }
        return Optional.of(String.valueOf(character).getBytes(StandardCharsets.UTF_8));
    }

    private Optional<String> modifiedCursorSequence(int keyCode, int modifiersEx, boolean applicationCursorKeys) {
        if (applicationCursorKeys || modifiersEx == 0) {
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

    private static Optional<byte[]> bytes(String value) {
        return Optional.of(value.getBytes(StandardCharsets.UTF_8));
    }
}
