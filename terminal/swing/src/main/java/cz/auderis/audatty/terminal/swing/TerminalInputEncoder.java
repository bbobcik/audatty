package cz.auderis.audatty.terminal.swing;

import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

public final class TerminalInputEncoder {

    public Optional<byte[]> encode(KeyEvent event) {
        if (event.getID() == KeyEvent.KEY_TYPED) {
            return encodeTyped(event);
        }
        if (event.getID() == KeyEvent.KEY_PRESSED) {
            return encodePressed(event);
        }
        return Optional.empty();
    }

    public byte[] encodePaste(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private Optional<byte[]> encodeTyped(KeyEvent event) {
        char character = event.getKeyChar();
        if (character == KeyEvent.CHAR_UNDEFINED || Character.isISOControl(character)) {
            return Optional.empty();
        }
        return Optional.of(String.valueOf(character).getBytes(StandardCharsets.UTF_8));
    }

    private Optional<byte[]> encodePressed(KeyEvent event) {
        return switch (event.getKeyCode()) {
            case KeyEvent.VK_ENTER -> bytes("\r");
            case KeyEvent.VK_BACK_SPACE -> bytes("\u007F");
            case KeyEvent.VK_TAB -> bytes("\t");
            case KeyEvent.VK_ESCAPE -> bytes("\u001B");
            case KeyEvent.VK_DELETE -> bytes("\u001B[3~");
            case KeyEvent.VK_UP -> bytes("\u001B[A");
            case KeyEvent.VK_DOWN -> bytes("\u001B[B");
            case KeyEvent.VK_RIGHT -> bytes("\u001B[C");
            case KeyEvent.VK_LEFT -> bytes("\u001B[D");
            case KeyEvent.VK_HOME -> bytes("\u001B[H");
            case KeyEvent.VK_END -> bytes("\u001B[F");
            case KeyEvent.VK_PAGE_UP -> bytes("\u001B[5~");
            case KeyEvent.VK_PAGE_DOWN -> bytes("\u001B[6~");
            default -> Optional.empty();
        };
    }

    private static Optional<byte[]> bytes(String value) {
        return Optional.of(value.getBytes(StandardCharsets.UTF_8));
    }
}
