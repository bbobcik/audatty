package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Toolkit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class SessionAttentionSound {
    private final AtomicBoolean playing = new AtomicBoolean();

    public void play(Consumer<String> diagnostic) {
        if (!playing.compareAndSet(false, true)) return;
        Thread.startVirtualThread(() -> {
            try {
                var resource = SessionAttentionSound.class.getResource("/cz/auderis/audatty/app/media/session-attention.wav");
                if (resource == null) throw new java.io.IOException("Missing cue");
                TimeoutWarningSound.playWave(resource);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException | javax.sound.sampled.UnsupportedAudioFileException
                     | javax.sound.sampled.LineUnavailableException | IllegalArgumentException failure) {
                String guidance = OperationDiagnostics.report(LoggerFactory.getLogger(SessionAttentionSound.class),
                        "Play session notification", "SESSION_SOUND_UNAVAILABLE",
                        "Audatty used the system beep. Check your playback device or reinstall the bundled cue.");
                SwingUtilities.invokeLater(() -> {
                    Toolkit.getDefaultToolkit().beep();
                    diagnostic.accept(guidance);
                });
            } finally {
                playing.set(false);
            }
        });
    }
}
