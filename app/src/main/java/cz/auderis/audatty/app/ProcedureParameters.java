package cz.auderis.audatty.app;

import java.util.Optional;

/** A value asked for at each use of a sequence, written as {@code ${type:name}}. */
final class ProcedureParameters {
    private static final int MAX_VALUE = 1024;

    record Parameter(String type, String name) {
        String label() { return name + " (" + type + ")"; }
    }

    private ProcedureParameters() {}

    /** The text that an entered value becomes, or nothing when the value does not suit the type. */
    static Optional<String> argument(String type, String value) {
        if (value == null || value.length() > MAX_VALUE || value.chars().anyMatch(Character::isISOControl)) {
            return Optional.empty();
        }
        return switch (type) {
            case "text" -> Optional.of("'" + value.replace("'", "'\\''") + "'");
            case "integer" -> value.matches("-?[0-9]{1,9}") ? Optional.of(value) : Optional.empty();
            case "word" -> value.matches("[A-Za-z0-9_.-]+") ? Optional.of(value) : Optional.empty();
            default -> Optional.empty();
        };
    }
}
