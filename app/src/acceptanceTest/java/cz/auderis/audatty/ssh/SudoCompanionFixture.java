package cz.auderis.audatty.ssh;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

public final class SudoCompanionFixture {
    private final PipedInputStream input = new PipedInputStream();
    private final PipedOutputStream events;
    private final ByteArrayOutputStream responses = new ByteArrayOutputStream();
    private final AtomicBoolean closed = new AtomicBoolean();

    public SudoCompanionFixture() throws IOException {
        events = new PipedOutputStream(input);
    }

    public SshSudoCompanion companion() {
        return new SshSudoCompanion(input, responses, () -> {
            try {
                events.close();
                input.close();
                closed.set(true);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }, System::nanoTime);
    }

    public void request() throws IOException {
        events.write("ASK 1\n".getBytes(StandardCharsets.US_ASCII));
        events.flush();
    }

    public boolean closed() { return closed.get(); }
    public int responseBytes() { return responses.size(); }
}
