package cz.auderis.audatty.app.config;

import javax.swing.JFrame;

/**
 * Supplies shared state needed by a configuration tab editor.
 */
public record ConfigurationEditorContext(
        JFrame owner,
        ConfigurationTarget target
) {
}
