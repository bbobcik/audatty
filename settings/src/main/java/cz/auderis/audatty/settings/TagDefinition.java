package cz.auderis.audatty.settings;

import java.util.List;

/** A personal inventory tag with a stable ID, an optional presentation color and an optional platform. */
public record TagDefinition(String id, String label, String color, SessionAttentionSettings notifications,
                            TagPlatform platform) {
    public TagDefinition(String id, String label, String color) {
        this(id, label, color, null, null);
    }
    public static final List<String> COLORS = List.of("blue", "teal", "green", "yellow", "orange", "red", "purple", "gray");

    public TagDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("A tag requires an ID.");
        }
        label = label == null ? "" : label.strip();
        if (label.isEmpty() || label.codePointCount(0, label.length()) > 60 || label.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter a tag label of 1 to 60 characters without control characters.");
        }
        if (color != null && !COLORS.contains(color)) {
            throw new IllegalArgumentException("Select a tag color from the palette.");
        }
    }

    public TagDefinition withPresentation(String label, String color) {
        return new TagDefinition(id, label, color, notifications, platform);
    }

    public TagDefinition withNotifications(SessionAttentionSettings notifications) {
        return new TagDefinition(id, label, color, notifications, platform);
    }

    public TagDefinition withPlatform(TagPlatform platform) {
        return new TagDefinition(id, label, color, notifications, platform);
    }
}
