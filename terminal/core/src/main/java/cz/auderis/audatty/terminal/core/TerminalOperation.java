package cz.auderis.audatty.terminal.core;

import java.util.HashMap;
import java.util.Map;

/**
 * Normalized terminal operation emitted by a parser.
 *
 * <p>The operation stream is a renderer-independent contract used to replay
 * parser behavior and to support future parser variants.</p>
 */
public record TerminalOperation(TerminalOperationType type, Map<String, String> attributes) {

    public TerminalOperation {
        if (type == null) {
            throw new IllegalArgumentException("Terminal operation type must be specified");
        }
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /**
     * Handles the print text operation.
     */
    public static TerminalOperation printText(String text) {
        return new TerminalOperation(TerminalOperationType.PRINT_TEXT, Map.of("text", text == null ? "" : text));
    }

    /**
     * Handles the control operation.
     */
    public static TerminalOperation control(String name) {
        return new TerminalOperation(TerminalOperationType.CONTROL, Map.of("name", name));
    }

    /**
     * Handles the cursor move operation.
     */
    public static TerminalOperation cursorMove(int columns, int rows) {
        return new TerminalOperation(TerminalOperationType.CURSOR_MOVE, Map.of(
                "columns", Integer.toString(columns),
                "rows", Integer.toString(rows)));
    }

    /**
     * Handles the cursor position operation.
     */
    public static TerminalOperation cursorPosition(int column, int row) {
        return new TerminalOperation(TerminalOperationType.CURSOR_POSITION, Map.of(
                "column", Integer.toString(column),
                "row", Integer.toString(row)));
    }

    /**
     * Handles the simple operation.
     */
    public static TerminalOperation simple(TerminalOperationType type) {
        return new TerminalOperation(type, Map.of());
    }

    /**
     * Handles the with count operation.
     */
    public static TerminalOperation withCount(TerminalOperationType type, int count) {
        return new TerminalOperation(type, Map.of("count", Integer.toString(count)));
    }

    /**
     * Handles the mode operation.
     */
    public static TerminalOperation mode(String name, boolean enabled) {
        return new TerminalOperation(TerminalOperationType.MODE, Map.of(
                "name", name,
                "enabled", Boolean.toString(enabled)));
    }

    /**
     * Handles the style operation.
     */
    public static TerminalOperation style(TerminalTextStyle style) {
        if (style == null) {
            throw new IllegalArgumentException("Terminal text style must be specified");
        }
        Map<String, String> attributes = new HashMap<>();
        attributes.put("bold", Boolean.toString(style.bold()));
        attributes.put("faint", Boolean.toString(style.faint()));
        attributes.put("italic", Boolean.toString(style.italic()));
        attributes.put("underline", Boolean.toString(style.underline()));
        attributes.put("strikethrough", Boolean.toString(style.strikethrough()));
        attributes.put("inverse", Boolean.toString(style.inverse()));
        attributes.put("blink", Boolean.toString(style.blink()));
        attributes.put("invisible", Boolean.toString(style.invisible()));
        attributes.put("overline", Boolean.toString(style.overline()));
        attributes.put("underlineStyle", style.underlineStyle()
                                              .name());
        putColor(attributes, "foreground", style.foreground());
        putColor(attributes, "background", style.background());
        return new TerminalOperation(TerminalOperationType.STYLE, attributes);
    }

    /**
     * Coordinates the put color helper behavior for the surrounding workflow.
     */
    private static void putColor(Map<String, String> attributes, String prefix, TerminalColor color) {
        if (color instanceof TerminalColor.Indexed(int index)) {
            attributes.put(prefix + ".type", "indexed");
            attributes.put(prefix + ".index", Integer.toString(index));
        } else if (color instanceof TerminalColor.Rgb(int red, int green, int blue)) {
            attributes.put(prefix + ".type", "rgb");
            attributes.put(prefix + ".red", Integer.toString(red));
            attributes.put(prefix + ".green", Integer.toString(green));
            attributes.put(prefix + ".blue", Integer.toString(blue));
        } else {
            attributes.put(prefix + ".type", "default");
        }
    }

    /**
     * Handles the int attribute operation.
     */
    public int intAttribute(String name, int defaultValue) {
        try {
            final String attributeValue = attribute(name);
            return Integer.parseInt(attributeValue);
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    /**
     * Handles the attribute operation.
     */
    public String attribute(String name) {
        return attributes.getOrDefault(name, "");
    }

    /**
     * Returns whether boolean attribute is true for the current state.
     */
    public boolean booleanAttribute(String name, boolean defaultValue) {
        String value = attribute(name);
        return value.isBlank() ? defaultValue : Boolean.parseBoolean(value);
    }

}
