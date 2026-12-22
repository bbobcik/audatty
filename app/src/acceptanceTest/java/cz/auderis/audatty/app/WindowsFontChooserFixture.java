package cz.auderis.audatty.app;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

final class WindowsFontChooserFixture {
    private static final int OWNER = 4;
    private static final int FONT_FAMILY = 0x470;
    private static final int FONT_STYLE = 0x471;
    private static final int FONT_SIZE = 0x472;
    private static final int COMBO_COUNT = 0x146;
    private static final int COMBO_SELECT_TEXT = 0x14d;
    private static final int COMBO_SELECT_INDEX = 0x14e;
    private static final int SELECTION_CHANGED = 1;
    private static final int COMMAND = 0x111;
    private static final int OK = 1;
    private static final int CANCEL = 2;

    private WindowsFontChooserFixture() {}

    static void choose(GuiWorkspaceFixture app, String family, int size, boolean accept) throws InterruptedException {
        Pointer owner = GuiWorkspaceFixture.edt(() -> Native.getWindowPointer(app.frame));
        User32 windows = Native.load("user32", User32.class);
        app.clickLater("Choose Font…");
        Pointer dialog = waitForDialog(windows, owner);
        int answer = CANCEL;
        try {
            Pointer familyCombo = windows.GetDlgItem(dialog, FONT_FAMILY);
            try (var text = new Memory((family.length() + 1L) * Native.WCHAR_SIZE)) {
                text.setWideString(0, family);
                Pointer chosen = windows.SendMessageW(familyCombo, COMBO_SELECT_TEXT, value(-1), text);
                assertThat(Pointer.nativeValue(chosen)).isNotEqualTo(-1);
            }
            selectionChanged(windows, dialog, FONT_FAMILY, familyCombo);
            Pointer styleCombo = windows.GetDlgItem(dialog, FONT_STYLE);
            int styles = (int) Pointer.nativeValue(windows.SendMessageW(styleCombo, COMBO_COUNT, null, null));
            assertThat(styles).isEqualTo(4);
            windows.SendMessageW(styleCombo, COMBO_SELECT_INDEX, value(styles - 1), null);
            selectionChanged(windows, dialog, FONT_STYLE, styleCombo);
            assertThat(windows.SetDlgItemTextW(dialog, FONT_SIZE, new WString(Integer.toString(size)))).isTrue();
            answer = accept ? OK : CANCEL;
        } finally {
            windows.PostMessageW(dialog, COMMAND, value(answer), null);
            // A second call must not pick up the previous owned dialog while its close message is pending.
            long expires = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (owner.equals(windows.GetWindow(dialog, OWNER)) && System.nanoTime() < expires) Thread.sleep(20);
            assertThat(windows.GetWindow(dialog, OWNER)).isNotEqualTo(owner);
        }
    }

    private static Pointer waitForDialog(User32 windows, Pointer owner) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            Pointer dialog = null;
            while ((dialog = windows.FindWindowExW(null, dialog, new WString("#32770"), null)) != null) {
                // The dialog exists before it has finished filling its controls and would overwrite an early choice.
                if (owner.equals(windows.GetWindow(dialog, OWNER)) && windows.IsWindowVisible(dialog)) return dialog;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Expected the owned Windows Font dialog");
    }

    private static void selectionChanged(User32 windows, Pointer dialog, int controlId, Pointer combo) {
        windows.SendMessageW(dialog, COMMAND, value(controlId | (SELECTION_CHANGED << 16)), combo);
    }

    private static Pointer value(int value) {
        return Pointer.createConstant(value);
    }

    public interface User32 extends StdCallLibrary {
        boolean IsWindowVisible(Pointer window);
        Pointer FindWindowExW(Pointer parent, Pointer after, WString className, WString title);
        Pointer GetWindow(Pointer window, int relationship);
        Pointer GetDlgItem(Pointer dialog, int id);
        boolean SetDlgItemTextW(Pointer dialog, int id, WString text);
        Pointer SendMessageW(Pointer window, int message, Pointer word, Pointer data);
        boolean PostMessageW(Pointer window, int message, Pointer word, Pointer data);
    }
}
