package cz.auderis.audatty.terminal.core;

import java.util.Map;

public record TerminalOperation(TerminalOperationType type, Map<String, String> attributes) {

    public TerminalOperation {
        if (type == null) {
            throw new IllegalArgumentException("Terminal operation type must be specified");
        }
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    public static TerminalOperation printText(String text) {
        return new TerminalOperation(TerminalOperationType.PRINT_TEXT, Map.of("text", text == null ? "" : text));
    }

    public static TerminalOperation control(String name) {
        return new TerminalOperation(TerminalOperationType.CONTROL, Map.of("name", name));
    }

    public static TerminalOperation cursorMove(int columns, int rows) {
        return new TerminalOperation(TerminalOperationType.CURSOR_MOVE, Map.of(
                "columns", Integer.toString(columns),
                "rows", Integer.toString(rows)));
    }

    public static TerminalOperation cursorPosition(int column, int row) {
        return new TerminalOperation(TerminalOperationType.CURSOR_POSITION, Map.of(
                "column", Integer.toString(column),
                "row", Integer.toString(row)));
    }

    public static TerminalOperation simple(TerminalOperationType type) {
        return new TerminalOperation(type, Map.of());
    }

    public static TerminalOperation withCount(TerminalOperationType type, int count) {
        return new TerminalOperation(type, Map.of("count", Integer.toString(count)));
    }

    public static TerminalOperation mode(String name, boolean enabled) {
        return new TerminalOperation(TerminalOperationType.MODE, Map.of(
                "name", name,
                "enabled", Boolean.toString(enabled)));
    }

    public String attribute(String name) {
        return attributes.getOrDefault(name, "");
    }

    public int intAttribute(String name, int defaultValue) {
        try {
            return Integer.parseInt(attribute(name));
        } catch (NumberFormatException exception) {
            return defaultValue;
        }
    }

    public boolean booleanAttribute(String name, boolean defaultValue) {
        String value = attribute(name);
        return value.isBlank() ? defaultValue : Boolean.parseBoolean(value);
    }

}
