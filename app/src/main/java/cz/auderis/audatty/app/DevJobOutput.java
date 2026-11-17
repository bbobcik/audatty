package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.EvidenceText;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol;

import java.nio.charset.StandardCharsets;

/** Tracks bounded development-job output under the owning service's lock. */
final class DevJobOutput {
    private final Stream stdout = new Stream();
    private final Stream stderr = new Stream();
    private boolean countsFinal;

    void append(SshDevJobProtocol.Kind kind, String text) {
        (kind == SshDevJobProtocol.Kind.STDOUT ? stdout : stderr).append(text);
    }

    void finish(SshDevJobProtocol.Event event) {
        stdout.finish(event.stdoutBytes(), event.stdoutTruncated());
        stderr.finish(event.stderrBytes(), event.stderrTruncated());
        countsFinal = true;
    }

    String preview() {
        return EvidenceText.bound(combined());
    }

    boolean truncated(String preview) {
        return stdout.truncated || stderr.truncated || utf8Length(preview) < utf8Length(combined());
    }

    long stdoutBytes() { return stdout.bytes; }
    long stderrBytes() { return stderr.bytes; }
    boolean stdoutTruncated() { return stdout.truncated; }
    boolean stderrTruncated() { return stderr.truncated; }
    boolean countsFinal() { return countsFinal; }

    private String combined() {
        return stdout.text + "\n[stderr]\n" + stderr.text;
    }

    private static int utf8Length(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    private static final class Stream {
        private String text = "";
        private long bytes;
        private boolean truncated;

        private void append(String chunk) {
            String candidate = text + chunk;
            text = EvidenceText.bound(candidate);
            bytes += utf8Length(chunk);
            truncated |= text.length() != candidate.length();
        }

        private void finish(long bytes, boolean truncated) {
            this.bytes = bytes;
            this.truncated |= truncated;
        }
    }
}
