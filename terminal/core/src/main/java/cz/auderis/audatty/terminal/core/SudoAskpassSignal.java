package cz.auderis.audatty.terminal.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** A private terminal request for session-bound sudo input. */
public record SudoAskpassSignal(Kind kind, String token, String user, String host, String command) {
    public static final String OSC = "8249";
    private static final Pattern TOKEN = Pattern.compile("[a-f0-9]{32}");
    public enum Kind { CHALLENGE, READY, RECEIPT, FINISHED }

    public static SudoAskpassSignal parse(String value, int payloadBytes) {
        if (payloadBytes > 4096 || value.length() > 4096) return null;
        String[] fields = value.split(";", -1);
        if (fields.length < 4 || !"audatty-sudo".equals(fields[0]) || !"1".equals(fields[1])
                || !TOKEN.matcher(fields[3]).matches()) return null;
        try {
            Kind kind = switch (fields[2]) {
                case "challenge" -> Kind.CHALLENGE;
                case "ready" -> Kind.READY;
                case "receipt" -> Kind.RECEIPT;
                case "finished" -> Kind.FINISHED;
                default -> null;
            };
            if (kind == null || fields.length != (kind == Kind.READY ? 7 : 4)) return null;
            return kind == Kind.READY
                    ? new SudoAskpassSignal(kind, fields[3], decode(fields[4]), decode(fields[5]), decode(fields[6]))
                    : new SudoAskpassSignal(kind, fields[3], "", "", "");
        } catch (IllegalArgumentException | CharacterCodingException invalid) {
            return null;
        }
    }

    private static String decode(String value) throws CharacterCodingException {
        if (value.length() > 2048) throw new IllegalArgumentException();
        String result = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(HexFormat.of().parseHex(value))).toString();
        if (result.codePoints().anyMatch(cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                || cp == 0x2028 || cp == 0x2029)) throw new IllegalArgumentException();
        return result;
    }

    @Override public String toString() { return "Sudo askpass " + kind; }
}
