package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;

import java.io.IOException;

/** A reviewed replacement. The owning desktop controller serializes commits. */
record ConfigurationEdit(ApplicationSettings baseline, ApplicationSettings candidate) {
    @FunctionalInterface
    interface Writer {
        void save(ApplicationSettings settings) throws IOException;
    }

    boolean commit(ApplicationSettings current, Writer writer, Runnable publish) throws IOException {
        if (baseline != current) {
            return false;
        }
        writer.save(candidate);
        publish.run();
        return true;
    }
}
