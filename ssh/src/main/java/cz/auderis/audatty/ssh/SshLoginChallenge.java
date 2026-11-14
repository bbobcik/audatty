package cz.auderis.audatty.ssh;

import org.apache.sshd.client.auth.keyboard.UserInteraction;
import org.apache.sshd.client.session.ClientSession;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/** Bounds untrusted login challenges and hands transient answers back to MINA. */
final class SshLoginChallenge implements UserInteraction {
    private static final int MAX_ROUNDS = 8;
    private static final int MAX_QUESTIONS = 8;
    private static final int MAX_TEXT = 1024;
    private static final int MAX_ANSWER = 1024;

    private final SshAuthPrompt.Challenge prompt;
    private final SshAuthPrompt.Destination destination;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicBoolean finished = new AtomicBoolean();
    private final AtomicBoolean responded = new AtomicBoolean();
    private final AtomicReference<PendingPrompt> pending = new AtomicReference<>();
    private int rounds;

    SshLoginChallenge(SshAuthPrompt.Challenge prompt, SshAuthPrompt.Destination destination) {
        this.prompt = prompt;
        this.destination = destination;
    }

    @Override
    public boolean isInteractionAllowed(ClientSession session) {
        return !finished.get() && !cancelled.get() && !session.isClosing() && !session.isClosed()
                && destination.account().equals(session.getUsername());
    }

    @Override
    public String[] interactive(ClientSession session, String name, String instructions, String language,
                                String[] questions, boolean[] echo) {
        if (!isInteractionAllowed(session) || ++rounds > MAX_ROUNDS || questions.length > MAX_QUESTIONS
                || questions.length != echo.length) {
            return cancel();
        }
        var request = new ArrayList<SshAuthPrompt.Question>(questions.length);
        for (int i = 0; i < questions.length; i++) {
            request.add(new SshAuthPrompt.Question(display(questions[i]), echo[i]));
        }
        List<char[]> answers = null;
        try {
            answers = awaitPrompt(new SshAuthPrompt.Round(rounds, display(name), display(instructions), request));
            if (answers == null || !isInteractionAllowed(session) || answers.size() != questions.length
                    || answers.stream().anyMatch(answer -> answer == null || answer.length > MAX_ANSWER)) {
                return cancel();
            }
            String[] encoded = new String[answers.size()];
            for (int i = 0; i < answers.size(); i++) {
                encoded[i] = new String(answers.get(i));
            }
            responded.set(true);
            return encoded;
        } catch (IOException | RuntimeException failure) {
            return cancel();
        } finally {
            clear(answers);
        }
    }

    private List<char[]> awaitPrompt(SshAuthPrompt.Round round) throws IOException {
        var result = new CompletableFuture<List<char[]>>();
        Thread worker = Thread.ofVirtual().name("audatty-ssh-challenge").unstarted(() -> {
            List<char[]> answer = null;
            try {
                if (!finished.get()) {
                    answer = prompt.respond(destination, round);
                }
            } catch (IOException | RuntimeException ignored) {
                // No prompt exception or server text crosses the authentication boundary.
            } finally {
                if (!result.complete(answer)) {
                    clear(answer);
                }
            }
        });
        var request = new PendingPrompt(worker, result);
        pending.set(request);
        if (finished.get()) {
            result.complete(null);
        }
        worker.start();
        try {
            return result.get();
        } catch (InterruptedException interrupted) {
            result.thenAccept(SshLoginChallenge::clear);
            worker.interrupt();
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException impossible) {
            return null;
        } finally {
            pending.compareAndSet(request, null);
        }
    }

    private static void clear(List<char[]> answers) {
        if (answers != null) {
            answers.stream().filter(Objects::nonNull).forEach(answer -> Arrays.fill(answer, '\0'));
        }
    }

    void finish() {
        finished.set(true);
        PendingPrompt request = pending.get();
        if (request != null) {
            request.result().complete(null);
            request.worker().interrupt();
        }
    }

    private record PendingPrompt(Thread worker, CompletableFuture<List<char[]>> result) {}

    boolean cancelled() {
        return cancelled.get();
    }

    boolean responded() {
        return responded.get();
    }

    private String[] cancel() {
        cancelled.set(true);
        return null;
    }

    private static String display(String text) {
        var result = new StringBuilder();
        text.codePoints().limit(MAX_TEXT).forEach(c -> {
            boolean invisible = Character.isISOControl(c) || Character.getType(c) == Character.FORMAT;
            result.appendCodePoint(invisible ? ' ' : c);
        });
        return result.toString();
    }

    @Override
    public String getUpdatedPassword(ClientSession session, String prompt, String language) {
        return null;
    }
}
