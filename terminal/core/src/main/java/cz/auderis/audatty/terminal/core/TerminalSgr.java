package cz.auderis.audatty.terminal.core;

import java.util.List;

/** Decodes SGR parameters into an immutable terminal text style. */
final class TerminalSgr {
    private TerminalSgr() {}

    /**
     * Applies SGR parameters to the current text style.
     * <p>
     * The implementation supports reset, text attributes (bold, faint, italic,
     * underline styles, blink, inverse, conceal, strikethrough, overline), ANSI
     * and bright colors, and 256-color and 24-bit colors in both the
     * semicolon form ({@code 38;2;r;g;b}) and the ITU T.416 colon form
     * ({@code 38:2::r:g:b}).
     * Unknown style codes are ignored so a later supported code in the same
     * sequence can still take effect.
     */
    static TerminalTextStyle apply(List<int[]> parsed, TerminalTextStyle currentStyle) {
        List<int[]> codes = parsed.isEmpty() ? List.<int[]>of(new int[] { 0 }) : parsed;
        TerminalTextStyle style = currentStyle;
        for (int index = 0; index < codes.size(); index++) {
            final int[] parameter = codes.get(index);
            final int code = Math.max(0, parameter[0]);
            switch (code) {
                case 0 -> style = TerminalTextStyle.defaults();
                case 1 -> style = style.withBold(true);
                case 2 -> style = style.withFaint(true);
                case 3 -> style = style.withItalic(true);
                case 4 -> style = style.withUnderlineStyle(parameter.length > 1 ? underlineStyle(parameter[1]) : TerminalUnderlineStyle.SINGLE);
                case 5, 6 -> style = style.withBlink(true);
                case 7 -> style = style.withInverse(true);
                case 8 -> style = style.withInvisible(true);
                case 9 -> style = style.withStrikethrough(true);
                case 21 -> style = style.withUnderlineStyle(TerminalUnderlineStyle.DOUBLE);
                case 22 -> style = style.withBold(false)
                                        .withFaint(false);
                case 23 -> style = style.withItalic(false);
                case 24 -> style = style.withUnderlineStyle(TerminalUnderlineStyle.NONE);
                case 25 -> style = style.withBlink(false);
                case 27 -> style = style.withInverse(false);
                case 28 -> style = style.withInvisible(false);
                case 29 -> style = style.withStrikethrough(false);
                case 39 -> style = style.withForeground(TerminalColor.defaults());
                case 49 -> style = style.withBackground(TerminalColor.defaults());
                case 53 -> style = style.withOverline(true);
                case 55 -> style = style.withOverline(false);
                case 38, 48, 58 -> {
                    ExtendedColor extended = extendedColor(codes, index);
                    index = extended.lastIndex();
                    if (extended.color() != null) {
                        if (code == 38) {
                            style = style.withForeground(extended.color());
                        } else if (code == 48) {
                            style = style.withBackground(extended.color());
                        }
                    }
                }
                default -> {
                    if (code >= 30 && code <= 37) {
                        style = style.withForeground(TerminalColor.indexed(code - 30));
                    } else if (code >= 40 && code <= 47) {
                        style = style.withBackground(TerminalColor.indexed(code - 40));
                    } else if (code >= 90 && code <= 97) {
                        style = style.withForeground(TerminalColor.indexed(code - 90 + 8));
                    } else if (code >= 100 && code <= 107) {
                        style = style.withBackground(TerminalColor.indexed(code - 100 + 8));
                    }
                }
            }
        }
        return style;
    }

    private static TerminalUnderlineStyle underlineStyle(int value) {
        return switch (value) {
            case 0 -> TerminalUnderlineStyle.NONE;
            case 2 -> TerminalUnderlineStyle.DOUBLE;
            case 3 -> TerminalUnderlineStyle.CURLY;
            case 4 -> TerminalUnderlineStyle.DOTTED;
            case 5 -> TerminalUnderlineStyle.DASHED;
            default -> TerminalUnderlineStyle.SINGLE;
        };
    }

    /**
     * Decodes an extended color starting at {@code index}.
     * The colon form keeps all arguments inside one parameter; the semicolon
     * form consumes the following parameters.
     */
    private static ExtendedColor extendedColor(List<int[]> codes, int index) {
        final int[] parameter = codes.get(index);
        if (parameter.length > 1) {
            final int kind = parameter[1];
            if (kind == 5 && parameter.length > 2) {
                return new ExtendedColor(indexedColor(parameter[2]), index);
            }
            if (kind == 2) {
                // 38:2:<colorspace>:r:g:b, tolerating the common 38:2:r:g:b variant.
                final int offset = parameter.length >= 6 ? 3 : 2;
                if (parameter.length >= offset + 3) {
                    return new ExtendedColor(rgbColor(parameter[offset], parameter[offset + 1], parameter[offset + 2]), index);
                }
            }
            return new ExtendedColor(null, index);
        }
        if (index + 1 >= codes.size()) {
            return new ExtendedColor(null, index);
        }
        final int kind = codes.get(index + 1)[0];
        if (kind == 5 && index + 2 < codes.size()) {
            return new ExtendedColor(indexedColor(codes.get(index + 2)[0]), index + 2);
        }
        if (kind == 2 && index + 4 < codes.size()) {
            return new ExtendedColor(rgbColor(codes.get(index + 2)[0], codes.get(index + 3)[0], codes.get(index + 4)[0]), index + 4);
        }
        return new ExtendedColor(null, codes.size() - 1);
    }

    private static TerminalColor indexedColor(int value) {
        return value < 0 || value > 255 ? null : TerminalColor.indexed(value);
    }

    private static TerminalColor rgbColor(int red, int green, int blue) {
        return TerminalColor.rgb(Math.clamp(red, 0, 255), Math.clamp(green, 0, 255), Math.clamp(blue, 0, 255));
    }

    private record ExtendedColor(TerminalColor color, int lastIndex) {
    }

}
