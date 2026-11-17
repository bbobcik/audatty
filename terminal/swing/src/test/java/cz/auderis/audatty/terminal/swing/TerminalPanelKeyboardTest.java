package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Drives real {@link KeyEvent}s through {@link TerminalPanel} listeners and
 * focused key bindings.
 */
class TerminalPanelKeyboardTest {

    private static final int CTRL = KeyEvent.CTRL_DOWN_MASK;
    private static final int SHIFT = KeyEvent.SHIFT_DOWN_MASK;
    private static final int ALT = KeyEvent.ALT_DOWN_MASK;

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "ENABLE_ALL,true,true", "DISABLE_KEYBOARD,false,true",
            "DISABLE_MOUSE,true,false", "DISABLE_ALL,false,false"
    })
    void appliesDeviceModeToDirectInputWhileDedicatedTextAndLocalCopyStillWork(
            TerminalInputMode mode, boolean keyboard, boolean mouse) throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> checkDeviceMode(mode, keyboard, mouse));
    }

    private static void checkDeviceMode(TerminalInputMode mode, boolean keyboard, boolean mouse) {
        var fixture = new Fixture();
        var panel = fixture.panel;
        panel.setSize(400, 120);
        panel.setInputMode(mode);
        fixture.dispatch(typed(0, 'k'));
        panel.pasteClipboardText(TerminalInputSource.KEYBOARD);
        panel.pasteClipboardText(TerminalInputSource.MOUSE);
        panel.pasteClipboardText(TerminalInputSource.OTHER);
        assertThat(fixture.emittedText()).isEqualTo((keyboard ? "kclipboard" : "")
                + (mouse ? "clipboard" : "") + (keyboard && mouse ? "clipboard" : ""));
        panel.acceptOutput("\u001b[?1000h\u001b[?1006h".getBytes(StandardCharsets.US_ASCII));
        panel.dispatchEvent(new java.awt.event.MouseEvent(panel, java.awt.event.MouseEvent.MOUSE_PRESSED,
                1L, 0, 15, 15, 1, false, java.awt.event.MouseEvent.BUTTON1));
        assertThat(fixture.emittedText().contains("\u001b[<")).isEqualTo(mouse);
        assertThat(panel.emitPasteText("dedicated")).isTrue();
        panel.acceptOutput("visible".getBytes(StandardCharsets.UTF_8));
        fixture.dispatch(pressed(CTRL | SHIFT, KeyEvent.VK_C));
        if (mouse) assertThat(fixture.clipboardText()).contains("visible");
        else assertThat(fixture.clipboardText()).isNotBlank().doesNotContain("clipboard");
        panel.setLocalInputBlocked(true);
        assertThat(panel.emitPasteText("blocked during hold")).isFalse();
    }

    static Stream<Arguments> keySequences() {
        return Stream.of(
                Arguments.of("ctrl-c sends interrupt", List.of(pressed(CTRL, KeyEvent.VK_C), typed(CTRL, '\u0003')), "\u0003"),
                Arguments.of("ctrl-v sends literal-next", List.of(pressed(CTRL, KeyEvent.VK_V), typed(CTRL, '\u0016')), "\u0016"),
                Arguments.of("alt-letter is sent once", List.of(pressed(ALT, KeyEvent.VK_X), typed(ALT, 'x')), "\u001Bx"),
                Arguments.of("alt-shift-letter keeps case", List.of(pressed(ALT | SHIFT, KeyEvent.VK_X), typed(ALT | SHIFT, 'X')), "\u001BX"),
                Arguments.of("altgr types character", List.of(pressed(CTRL | ALT, KeyEvent.VK_Q), typed(CTRL | ALT, '\\')), "\\"),
                Arguments.of("altgr types at sign", List.of(pressed(CTRL | ALT, KeyEvent.VK_V), typed(CTRL | ALT, '@')), "@"),
                Arguments.of("czech letter on digit key", List.of(pressed(0, KeyEvent.VK_2), typed(0, 'ě')), "ě"),
                Arguments.of("plain letter", List.of(pressed(0, KeyEvent.VK_A), typed(0, 'a')), "a"),
                Arguments.of("shift-tab sends backtab", List.of(pressed(SHIFT, KeyEvent.VK_TAB), typed(SHIFT, '\t')), "\u001B[Z"),
                Arguments.of("insert key", List.of(pressed(0, KeyEvent.VK_INSERT)), "\u001B[2~"),
                Arguments.of("enter via special binding", List.of(pressed(0, KeyEvent.VK_ENTER), typed(0, '\n')), "\r"),
                Arguments.of("ctrl-shift-letter left to application", List.of(pressed(CTRL | SHIFT, KeyEvent.VK_K), typed(CTRL | SHIFT, '\u000B')), ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("keySequences")
    void shouldEncodeKeySequence(String scenario, List<KeySpec> keys, String expectedInput) {
        // Given
        Fixture fixture = new Fixture();

        // When
        keys.forEach(fixture::dispatch);

        // Then
        assertThat(fixture.emittedText()).isEqualTo(expectedInput);
        assertThat(fixture.clipboardText()).isEqualTo("clipboard");
    }

    static Stream<Arguments> windowBindings() {
        return Stream.of(
                Arguments.of("ctrl-d is consumed by terminal", CTRL, KeyEvent.VK_D, false),
                Arguments.of("alt-f is consumed by terminal", ALT, KeyEvent.VK_F, false),
                Arguments.of("ctrl-shift-d reaches window", CTRL | SHIFT, KeyEvent.VK_D, true),
                Arguments.of("ctrl-comma reaches window", CTRL, KeyEvent.VK_COMMA, true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("windowBindings")
    void shouldOnlyLetUnhandledKeysReachAncestorBindings(String scenario, int modifiers, int keyCode, boolean expectedAncestorAction) {
        // Given
        Fixture fixture = new Fixture();
        JPanel ancestor = new JPanel();
        ancestor.add(fixture.panel);
        List<String> fired = new ArrayList<>();
        ancestor.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(keyCode, modifiers), "window-action");
        ancestor.getActionMap()
                .put("window-action", new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        fired.add("fired");
                    }
                });

        // When
        KeyEvent event = fixture.dispatch(pressed(modifiers, keyCode));

        // Then
        assertThat(fired.isEmpty()).isNotEqualTo(expectedAncestorAction);
        assertThat(event.isConsumed()).isTrue();
    }

    static Stream<Arguments> clipboardShortcuts() {
        return Stream.of(
                Arguments.of("ctrl-shift-c copies", pressed(CTRL | SHIFT, KeyEvent.VK_C), "hello", ""),
                Arguments.of("ctrl-insert copies", pressed(CTRL, KeyEvent.VK_INSERT), "hello", ""),
                Arguments.of("ctrl-shift-v pastes", pressed(CTRL | SHIFT, KeyEvent.VK_V), "clipboard", "clipboard"),
                Arguments.of("shift-insert pastes", pressed(SHIFT, KeyEvent.VK_INSERT), "clipboard", "clipboard"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("clipboardShortcuts")
    void shouldHandleClipboardShortcuts(String scenario, KeySpec key, String expectedClipboard, String expectedInput) {
        // Given
        Fixture fixture = new Fixture();
        fixture.panel.acceptOutput("hello".getBytes(StandardCharsets.UTF_8));

        // When
        KeyEvent event = fixture.dispatch(key);

        // Then
        assertThat(event.isConsumed()).isTrue();
        assertThat(fixture.clipboardText().strip()).isEqualTo(expectedClipboard);
        assertThat(fixture.emittedText()).isEqualTo(expectedInput);
    }

    @Test
    void shouldNotSuppressTypedCharacterAfterUnhandledPress() {
        // Given
        Fixture fixture = new Fixture();

        // When
        fixture.dispatch(pressed(ALT, KeyEvent.VK_X));
        fixture.dispatch(typed(ALT, 'x'));
        fixture.dispatch(pressed(SHIFT, KeyEvent.VK_SHIFT));
        fixture.dispatch(typed(SHIFT, 'Y'));

        // Then
        assertThat(fixture.emittedText()).isEqualTo("\u001BxY");
    }

    private static KeySpec pressed(int modifiers, int keyCode) {
        return new KeySpec(KeyEvent.KEY_PRESSED, modifiers, keyCode, KeyEvent.CHAR_UNDEFINED);
    }

    private static KeySpec typed(int modifiers, char character) {
        return new KeySpec(KeyEvent.KEY_TYPED, modifiers, KeyEvent.VK_UNDEFINED, character);
    }

    record KeySpec(int id, int modifiers, int keyCode, char keyChar) {

        @Override
        public String toString() {
            return KeyEvent.getModifiersExText(modifiers) + '+' + KeyEvent.getKeyText(keyCode) + '/' + (int) keyChar;
        }
    }

    private static final class Fixture {

        private final TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 3), 10));
        private final ByteArrayOutputStream emitted = new ByteArrayOutputStream();
        private final Clipboard clipboard = new Clipboard("test");

        Fixture() {
            panel.addInputListener(emitted::writeBytes);
            clipboard.setContents(new StringSelection("clipboard"), null);
            panel.useClipboard(clipboard);
        }

        KeyEvent dispatch(KeySpec key) {
            KeyEvent event = new KeyEvent(panel, key.id(), 0L, key.modifiers(), key.keyCode(), key.keyChar());
            panel.dispatchKeyEvent(event);
            return event;
        }

        String emittedText() {
            return emitted.toString(StandardCharsets.UTF_8);
        }

        String clipboardText() {
            try {
                return (String) clipboard.getData(DataFlavor.stringFlavor);
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        }
    }
}
