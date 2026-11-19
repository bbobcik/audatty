package cz.auderis.audatty.app.snippets;

import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.util.*;
import static cz.auderis.audatty.app.snippets.SnippetInstallPlan.*;

/** Canonical LF/UTF-8 records shared with the POSIX installer. */
public final class SnippetInstallManifest {
    public static final int MAX_BYTES = 1_048_576;
    public static final int MAX_RECORDS = 2048;
    private static final String HEADER = "audatty-plan;2\n";
    private SnippetInstallManifest() {}

    public static byte[] canonicalBytes(Manifest manifest) {
        var text = new StringBuilder(HEADER);
        if (manifest.records().size() > MAX_RECORDS) throw new IllegalArgumentException("Manifest exceeds record limit");
        for (var record : manifest.records()) {
            for (var field : record.fields().entrySet()) {
                text.append(record.kind().name().toLowerCase(Locale.ROOT)).append(';').append(record.id()).append(';')
                        .append(field.getKey()).append(';').append(HexFormat.of().formatHex(field.getValue().getBytes(StandardCharsets.UTF_8))).append('\n');
                if (text.length() > MAX_BYTES) throw new IllegalArgumentException("Manifest exceeds limit");
            }
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static Manifest parse(byte[] canonical) {
        if (canonical.length > MAX_BYTES) throw new IllegalArgumentException("Manifest exceeds limit");
        String text = decode(canonical);
        if (!text.startsWith(HEADER) || !text.endsWith("\n")) throw new IllegalArgumentException("Invalid manifest");
        var records = new ArrayList<ManifestRecord>();
        RecordKind kind = null;
        String id = null;
        var fields = new TreeMap<String, String>();
        var seen = new HashSet<String>();
        for (var line : text.substring(HEADER.length()).split("\n")) {
            if (line.isEmpty()) continue;
            var parts = line.split(";", -1);
            if (parts.length != 4) throw new IllegalArgumentException("Invalid manifest field");
            var nextKind = RecordKind.valueOf(parts[0].toUpperCase(Locale.ROOT));
            if (kind != nextKind || !Objects.equals(id, parts[1])) {
                if (kind != null) records.add(new ManifestRecord(kind, id, fields));
                if (records.size() >= MAX_RECORDS) throw new IllegalArgumentException("Manifest exceeds record limit");
                kind = nextKind; id = parts[1]; fields = new TreeMap<>();
                if (!seen.add(kind + "/" + id)) throw new IllegalArgumentException("Duplicate manifest record");
            }
            if (fields.putIfAbsent(parts[2], decode(HexFormat.of().parseHex(parts[3]))) != null)
                throw new IllegalArgumentException("Duplicate manifest field");
        }
        if (kind != null) records.add(new ManifestRecord(kind, id, fields));
        records.forEach(SnippetManifestSchema::validate);
        var manifest = new Manifest(records);
        if (!Arrays.equals(canonical, canonicalBytes(manifest))) throw new IllegalArgumentException("Noncanonical manifest");
        return manifest;
    }

    public static String sha256(Manifest manifest) { return digest(canonicalBytes(manifest)); }
    public static String digest(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException unavailable) { throw new IllegalStateException(unavailable); }
    }
    private static String decode(byte[] bytes) {
        try { return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString(); }
        catch (CharacterCodingException invalid) { throw new IllegalArgumentException("Invalid UTF-8 manifest", invalid); }
    }
}
