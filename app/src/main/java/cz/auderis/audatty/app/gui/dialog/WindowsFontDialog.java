package cz.auderis.audatty.app.gui.dialog;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.win32.StdCallLibrary;

import java.awt.Font;
import java.awt.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Windows common Font dialog and the GDI face names corresponding to its selections. */
final class WindowsFontDialog {
    private static final int INIT_TO_LOG_FONT = 0x00000040;
    private static final int NO_SIMULATIONS = 0x00001000;
    private static final int LIMIT_SIZE = 0x00002000;
    private static final int FORCE_FONT_EXIST = 0x00010000;
    private static final int SCALABLE_ONLY = 0x00020000;
    private static final int NO_SCRIPT_SELECT = 0x00800000;
    private static final int NO_VERTICAL_FONTS = 0x01000000;
    private static final int DEFAULT_CHARSET = 1;
    private static final int NORMAL_WEIGHT = 400;
    private static final int BOLD_WEIGHT = 700;
    private static final int FACE_SIZE = 32;

    private WindowsFontDialog() {}

    static FontChoice choose(Window owner, FontChoice initial, int defaultStyle, int minimum, int maximum) {
        Pointer handle = Native.getWindowPointer(owner);
        String family = windowsFamily(initial.family());
        Font display = initialFont(initial, family, defaultStyle);
        NativeFace startingFace = faces(family).stream()
                .filter(face -> face.name().equalsIgnoreCase(display.getFontName())
                        || face.name().equalsIgnoreCase(display.getFontName(Locale.ROOT)))
                .findFirst().orElse(null);

        var logFont = new LogFont();
        int dpi = user32().GetDpiForWindow(handle);
        logFont.height = -Math.round(Math.clamp(initial.size(), minimum, maximum) * (dpi == 0 ? 96 : dpi) / 72f);
        logFont.weight = startingFace == null ? (display.isBold() ? BOLD_WEIGHT : NORMAL_WEIGHT) : startingFace.weight();
        logFont.italic = (byte) ((startingFace == null ? display.isItalic() : startingFace.italic()) ? 1 : 0);
        logFont.setFamily(family);
        logFont.write();

        var chooser = new ChooseFont();
        chooser.structSize = chooser.size();
        chooser.owner = handle;
        chooser.logFont = logFont.getPointer();
        chooser.flags = INIT_TO_LOG_FONT | NO_SIMULATIONS | LIMIT_SIZE | FORCE_FONT_EXIST
                | SCALABLE_ONLY | NO_SCRIPT_SELECT | NO_VERTICAL_FONTS;
        chooser.minimum = minimum;
        chooser.maximum = maximum;
        CommonDialogs dialogs = Native.load("comdlg32", CommonDialogs.class);
        if (!dialogs.ChooseFontW(chooser)) {
            int error = dialogs.CommDlgExtendedError();
            if (error == 0) return null;
            throw new Unavailable("Windows returned font dialog error 0x" + Integer.toHexString(error));
        }
        logFont.read();
        String selectedFamily = Native.toString(logFont.faceName);
        int size = Math.round(chooser.pointSize / 10f);
        String selectedFace = selectFace(logFont, selectedFamily, size);
        return new FontChoice(selectedFamily, selectedFace, size);
    }

    private static String selectFace(LogFont selection, String family, int size) {
        return faces(family).stream()
                .filter(face -> face.weight() == selection.weight && face.italic() == (selection.italic != 0))
                .distinct()
                .map(face -> FontChoice.exactFace(face.name(), size))
                .filter(Objects::nonNull)
                .map(font -> font.getFontName(Locale.ROOT)).findFirst()
                .orElseThrow(() -> new Unavailable("Java could not load the face selected in the Windows font dialog"));
    }

    private static Font initialFont(FontChoice initial, String family, int defaultStyle) {
        Font display = initial.font(defaultStyle);
        if (family.equalsIgnoreCase(initial.family())) return display;
        int style = switch (FontChoice.variantLabel(initial.family(), display.getFontName(Locale.ROOT))) {
            case "Bold" -> Font.BOLD;
            case "Italic" -> Font.ITALIC;
            case "Bold Italic" -> Font.BOLD | Font.ITALIC;
            default -> Font.PLAIN;
        };
        return new Font(family, style, initial.size());
    }

    private static List<NativeFace> faces(String family) {
        var query = new LogFont();
        query.setFamily(family);
        User32 windows = user32();
        Pointer device = windows.GetDC(null);
        if (device == null) throw new Unavailable("Windows did not provide a font enumeration device context");
        try {
            List<NativeFace> faces = new ArrayList<>();
            Native.load("gdi32", Gdi32.class).EnumFontFamiliesExW(device, query, (font, metrics, type, context) -> {
                var entry = new EnumeratedFont(font);
                faces.add(new NativeFace(Native.toString(entry.fullName), entry.logFont.weight, entry.logFont.italic != 0));
                return 1;
            }, null, 0);
            return faces;
        } finally {
            windows.ReleaseDC(null, device);
        }
    }

    private static String windowsFamily(String family) {
        return switch (family.toLowerCase(Locale.ROOT)) {
            case "monospaced", "dialoginput" -> "Consolas";
            case "serif" -> "Times New Roman";
            case "sansserif", "dialog" -> "Arial";
            default -> family;
        };
    }

    private static User32 user32() {
        return Native.load("user32", User32.class);
    }

    private record NativeFace(String name, int weight, boolean italic) {}

    static final class Unavailable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Unavailable(String reason) {
            super(reason);
        }
    }

    public interface CommonDialogs extends StdCallLibrary {
        boolean ChooseFontW(ChooseFont chooser);
        int CommDlgExtendedError();
    }

    public interface User32 extends StdCallLibrary {
        int GetDpiForWindow(Pointer owner);
        Pointer GetDC(Pointer owner);
        int ReleaseDC(Pointer owner, Pointer device);
    }

    public interface Gdi32 extends StdCallLibrary {
        int EnumFontFamiliesExW(Pointer device, LogFont logFont, FontEnumeration callback, Pointer context, int flags);
    }

    public interface FontEnumeration extends StdCallLibrary.StdCallCallback {
        int invoke(Pointer font, Pointer metrics, int type, Pointer context);
    }

    @Structure.FieldOrder({"height", "width", "escapement", "orientation", "weight", "italic", "underline",
            "strikeOut", "charSet", "outPrecision", "clipPrecision", "quality", "pitchAndFamily", "faceName"})
    public static class LogFont extends Structure {
        public int height, width, escapement, orientation, weight;
        public byte italic, underline, strikeOut, charSet = DEFAULT_CHARSET, outPrecision, clipPrecision, quality, pitchAndFamily;
        public char[] faceName = new char[FACE_SIZE];

        void setFamily(String family) {
            family.getChars(0, Math.min(family.length(), faceName.length - 1), faceName, 0);
        }
    }

    @Structure.FieldOrder({"logFont", "fullName", "style", "script"})
    public static class EnumeratedFont extends Structure {
        public LogFont logFont;
        public char[] fullName = new char[64];
        public char[] style = new char[FACE_SIZE];
        public char[] script = new char[FACE_SIZE];

        EnumeratedFont(Pointer pointer) {
            super(pointer);
            read();
        }
    }

    @Structure.FieldOrder({"structSize", "owner", "device", "logFont", "pointSize", "flags", "color",
            "customData", "hook", "template", "instance", "style", "fontType", "alignment", "minimum", "maximum"})
    public static class ChooseFont extends Structure {
        public int structSize;
        public Pointer owner, device, logFont;
        public int pointSize, flags, color;
        public Pointer customData, hook, template, instance, style;
        public short fontType, alignment;
        public int minimum, maximum;
    }
}
