package cz.auderis.audatty.settings;

import java.util.BitSet;
import java.util.Locale;
import java.util.regex.Pattern;

/** Application-wide timestamp highlights for completed terminal commands. */
public record CommandHistorySettings(ExitHighlight first, ExitHighlight second) {
    private static final ExitHighlight DEFAULT_FIRST = new ExitHighlight("3", "#B45309");
    private static final ExitHighlight DEFAULT_SECOND = new ExitHighlight("128-255", "#B91C1C");

    public CommandHistorySettings {
        if (first == null) {
            first = DEFAULT_FIRST;
        }
        if (second == null) {
            second = DEFAULT_SECOND;
        }
    }

    public static CommandHistorySettings defaults() {
        return new CommandHistorySettings(DEFAULT_FIRST, DEFAULT_SECOND);
    }

    /** Returns the first matching color, or null for an unhighlighted timestamp. */
    public String colorFor(Integer exitCode) {
        if (exitCode == null || exitCode < 0 || exitCode > 255) {
            return null;
        }
        if (first.matches(exitCode)) {
            return first.color();
        }
        return second.matches(exitCode) ? second.color() : null;
    }

    public record ExitHighlight(String codes, String color) {
        private static final Pattern CODE_OR_RANGE = Pattern.compile("([0-9]{1,3})(?:\\s*-\\s*([0-9]{1,3}))?");
        private static final String INVALID_CODES =
                "Enter comma-separated exit codes or ascending ranges from 0 to 255, such as 3, 128-255.";

        public ExitHighlight {
            codes = codes == null ? "" : codes.strip();
            parseCodes(codes);
            if (color == null || !color.strip().matches("#[0-9a-fA-F]{6}")) {
                throw new IllegalArgumentException("Choose a highlight color in #RRGGBB format.");
            }
            color = color.strip().toUpperCase(Locale.ROOT);
        }

        private boolean matches(int exitCode) {
            return parseCodes(codes).get(exitCode);
        }

        private static BitSet parseCodes(String codes) {
            var matches = new BitSet(256);
            if (codes.isEmpty()) {
                return matches;
            }
            for (String token : codes.split(",", -1)) {
                var range = CODE_OR_RANGE.matcher(token.strip());
                if (!range.matches()) {
                    throw new IllegalArgumentException(INVALID_CODES);
                }
                int first = Integer.parseInt(range.group(1));
                int last = range.group(2) == null ? first : Integer.parseInt(range.group(2));
                if (last < first || last > 255) {
                    throw new IllegalArgumentException(INVALID_CODES);
                }
                matches.set(first, last + 1);
            }
            return matches;
        }
    }
}
