package cz.auderis.audatty.app.help.baker;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Kinds of topics with the sections that each one must have, in this order. */
enum TopicType {
    CONCEPT("Why it matters", "Related topics"),
    TASK("When to use it", "Before you start", "Steps", "Result", "If it fails", "Related topics"),
    SCREEN("Open it", "Controls", "Defaults and limits", "Related topics"),
    TROUBLESHOOTING("Message", "Likely causes", "Checks", "When to contact the administrator", "Related topics"),
    REFERENCE;

    private final List<String> sections;

    TopicType(String... sections) { this.sections = List.of(sections); }

    static TopicType of(String name) {
        return Arrays.stream(values()).filter(type -> type.label().equals(name)).findFirst().orElse(null);
    }

    static String names() {
        return Arrays.stream(values()).map(TopicType::label).collect(Collectors.joining(", "));
    }

    String label() { return name().toLowerCase(Locale.ROOT); }

    List<String> sections() { return sections; }

    /** The section, if any, that must hold numbered steps. */
    String steps() {
        return switch (this) {
            case TASK -> "Steps";
            case TROUBLESHOOTING -> "Checks";
            case CONCEPT, SCREEN, REFERENCE -> null;
        };
    }
}
