package cz.auderis.audatty.app.gui.editor;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.regex.Pattern;

/** Plain-text transformations shared by local snippet editors. */
final class SnippetText {
    static final Pattern LINE_BREAK = Pattern.compile("\r\n|\r|\n");
    private static final Pattern BASE64_WHITESPACE = Pattern.compile("[ \t\r\n]");

    enum Transform {
        LF, CRLF, CR, ENCODE_BASE64, DECODE_BASE64, TRIM_TRAILING, EXPAND_TABS, ADD_FINAL_BREAK, REMOVE_FINAL_BREAK
    }

    record Lines(String normalized, List<String> endings) {}

    private SnippetText() {}

    static Lines split(String text) {
        var endings = new ArrayList<String>();
        var matches = LINE_BREAK.matcher(text);
        var normalized = new StringBuilder(text.length());
        while (matches.find()) {
            endings.add(matches.group());
            matches.appendReplacement(normalized, "\n");
        }
        matches.appendTail(normalized);
        return new Lines(normalized.toString(), endings);
    }

    static String preferredEnding(List<String> endings) {
        var counts = new LinkedHashMap<String, Integer>();
        for (String ending : endings) counts.merge(ending, 1, Integer::sum);
        String preferred = "\n";
        int highest = 0;
        for (var entry : counts.entrySet()) {
            if (entry.getValue() > highest || entry.getValue() == highest && "\n".equals(entry.getKey())) {
                preferred = entry.getKey();
                highest = entry.getValue();
            }
        }
        return preferred;
    }

    static String transform(Transform action, String text, Charset charset, String ending, int column)
            throws CharacterCodingException {
        return switch (action) {
            case LF -> LINE_BREAK.matcher(text).replaceAll("\n");
            case CRLF -> LINE_BREAK.matcher(text).replaceAll("\r\n");
            case CR -> LINE_BREAK.matcher(text).replaceAll("\r");
            case ENCODE_BASE64 -> base64Encode(text, charset);
            case DECODE_BASE64 -> base64Decode(text, charset);
            case TRIM_TRAILING -> trimTrailing(text);
            case EXPAND_TABS -> expandTabs(text, column);
            case ADD_FINAL_BREAK -> text + ("\n".equals(ending) && text.endsWith("\r") ? "\r\n" : ending);
            case REMOVE_FINAL_BREAK -> removeFinalBreak(text);
        };
    }

    private static String base64Encode(String text, Charset charset) throws CharacterCodingException {
        byte[] bytes = encode(text, charset);
        try {
            return Base64.getEncoder().encodeToString(bytes);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    private static String base64Decode(String text, Charset charset) throws CharacterCodingException {
        byte[] bytes = Base64.getDecoder().decode(BASE64_WHITESPACE.matcher(text).replaceAll(""));
        try {
            return decode(bytes, charset);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    static byte[] encode(String text, Charset charset) throws CharacterCodingException {
        ByteBuffer buffer = charset.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(text));
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        if (buffer.hasArray()) Arrays.fill(buffer.array(), (byte) 0);
        return bytes;
    }

    static String decode(byte[] bytes, Charset charset) throws CharacterCodingException {
        return decode(ByteBuffer.wrap(bytes), charset);
    }

    static String decode(ByteBuffer bytes, Charset charset) throws CharacterCodingException {
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(bytes).toString();
    }

    private static String removeFinalBreak(String text) {
        if (text.endsWith("\r\n")) return text.substring(0, text.length() - 2);
        if (text.endsWith("\r") || text.endsWith("\n")) return text.substring(0, text.length() - 1);
        return text;
    }

    private static String trimTrailing(String text) {
        var result = new StringBuilder(text.length());
        var endings = LINE_BREAK.matcher(text);
        int start = 0;
        while (endings.find()) {
            result.append(text, start, trimEnd(text, start, endings.start()))
                    .append(text, endings.start(), endings.end());
            start = endings.end();
        }
        return result.append(text, start, trimEnd(text, start, text.length())).toString();
    }

    private static int trimEnd(String text, int start, int end) {
        while (end > start && (text.charAt(end - 1) == ' ' || text.charAt(end - 1) == '\t')) end--;
        return end;
    }

    static int columnAfter(String text) {
        int column = 0;
        for (int index = 0; index < text.length();) {
            int character = text.codePointAt(index);
            column += character == '\t' ? 4 - column % 4 : 1;
            index += Character.charCount(character);
        }
        return column;
    }

    private static String expandTabs(String text, int column) {
        var expanded = new StringBuilder(text.length());
        for (int index = 0; index < text.length();) {
            int character = text.codePointAt(index);
            if (character == '\t') {
                int spaces = 4 - column % 4;
                expanded.append(" ".repeat(spaces));
                column += spaces;
            } else {
                expanded.appendCodePoint(character);
                column = character == '\r' || character == '\n' ? 0 : column + 1;
            }
            index += Character.charCount(character);
        }
        return expanded.toString();
    }
}
