package cz.auderis.audatty.ssh;

import org.apache.sshd.client.session.ClientSession;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/** An askpass capability tied to one already authenticated transport. */
public final class SshSudoCompanion implements AutoCloseable {
    public record Activation(UUID id) {
        public Activation {
            java.util.Objects.requireNonNull(id);
        }

        public static Activation create() { return new Activation(UUID.randomUUID()); }
        /** Relative to the remote account's home directory. */
        public String askpassPath() { return ".audatty-sudo/" + id + "/askpass"; }
    }

    public static final class Request {
        private final long id;
        private final long receivedAt;

        private Request(long id, long receivedAt) {
            this.id = id;
            this.receivedAt = receivedAt;
        }
    }

    private static final long MAX_AGE = TimeUnit.SECONDS.toNanos(60);
    private final InputStream source;
    private final OutputStream sink;
    private final Runnable release;
    private final LongSupplier clock;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private final Object writeGate = new Object();

    SshSudoCompanion(InputStream source, OutputStream sink, Runnable release, LongSupplier clock) {
        this.source = source;
        this.sink = sink;
        this.release = release;
        this.clock = clock;
    }

    static SshSudoCompanion open(ClientSession session, Activation activation) throws IOException {
        String script;
        try (var asset = SshSudoCompanion.class.getResourceAsStream("sudo-companion.py")) {
            if (asset == null) throw new IOException("Sudo companion resource is missing");
            script = new String(asset.readAllBytes(), StandardCharsets.UTF_8);
        }
        var channel = session.createExecChannel("python3 -u -c '" + script.replace("'", "'\"'\"'") + "' " + activation.id());
        boolean opened = false;
        try {
            channel.setErr(OutputStream.nullOutputStream());
            channel.open().verify(Duration.ofSeconds(5));
            var result = new SshSudoCompanion(channel.getInvertedOut(), channel.getInvertedIn(),
                    () -> channel.close(true), System::nanoTime);
            var handshake = new FutureTask<>(result::readLine);
            Thread.startVirtualThread(handshake);
            if (!"READY".equals(handshake.get(5, TimeUnit.SECONDS))) {
                throw new IOException("Sudo companion did not report readiness");
            }
            opened = true;
            return result;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Sudo companion startup interrupted");
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException failure) {
            throw new IOException("Sudo companion startup failed");
        } finally {
            if (!opened) channel.close(true);
        }
    }

    /** The reader has one owner and may block until a request or channel closure. */
    public Request nextRequest() throws IOException {
        return nextRequest(() -> {});
    }

    public Request nextRequest(Runnable cancelled) throws IOException {
        while (!closed.get()) {
            String line = readLine();
            if (line == null) {
                close();
                return null;
            }
            if (!line.matches("(ASK|CANCEL) [1-9][0-9]{0,17}")) {
                close();
                throw new IOException("Invalid sudo companion event");
            }
            long id = Long.parseLong(line.substring(line.indexOf(' ') + 1));
            if (line.startsWith("CANCEL ")) {
                Request previous = pending.getAndUpdate(value -> value != null && value.id == id ? null : value);
                if (previous != null && previous.id == id) cancelled.run();
                continue;
            }
            Request request = new Request(id, clock.getAsLong());
            if (!pending.compareAndSet(null, request) || closed.get()) {
                close();
                throw new IOException("Overlapping or closed sudo companion request");
            }
            return request;
        }
        return null;
    }

    public boolean isPending(Request request) {
        return request != null && !closed.get() && pending.get() == request
                && clock.getAsLong() - request.receivedAt < MAX_AGE;
    }

    public boolean approve(Request request, char[] secret) throws IOException {
        if (secret.length == 0 || secret.length > 1024) return false;
        for (char character : secret) {
            if (character == '\n' || character == '\r' || character == '\0') return false;
        }
        var encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(secret));
        byte[] value = new byte[encoded.remaining()];
        byte[] frame = null;
        try {
            encoded.get(value);
            if (value.length > 1024) return false;
            frame = Base64.getEncoder().encode(value);
            return respond(request, frame);
        } finally {
            Arrays.fill(encoded.array(), (byte) 0);
            Arrays.fill(value, (byte) 0);
            if (frame != null) Arrays.fill(frame, (byte) 0);
        }
    }

    public boolean cancel(Request request) throws IOException {
        return respond(request, null);
    }

    private boolean respond(Request request, byte[] value) throws IOException {
        synchronized (writeGate) {
            if (!isPending(request) || !pending.compareAndSet(request, null)) return false;
            try {
                sink.write(((value == null ? "DENY " : "VALUE ") + request.id).getBytes(StandardCharsets.US_ASCII));
                if (value != null) {
                    sink.write(' ');
                    sink.write(value);
                }
                sink.write('\n');
                sink.flush();
                return true;
            } catch (IOException failure) {
                close();
                throw new IOException("Sudo companion response delivery is uncertain");
            }
        }
    }

    private String readLine() throws IOException {
        var line = new ByteArrayOutputStream(32);
        while (line.size() < 96) {
            int next = source.read();
            if (next < 0) return null;
            if (next == '\n') return line.toString(StandardCharsets.US_ASCII);
            line.write(next);
        }
        throw new IOException("Sudo companion event exceeded its limit");
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            pending.set(null);
            release.run();
        }
    }
}
