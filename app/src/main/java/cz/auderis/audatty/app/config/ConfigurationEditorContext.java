package cz.auderis.audatty.app.config;

import javax.swing.JFrame;

/**
 * Supplies shared state needed by a configuration tab editor.
 */
public record ConfigurationEditorContext(
        JFrame owner,
        ConfigurationTarget target,
        Object model
) {

    public ConfigurationEditorContext(JFrame owner, ConfigurationTarget target) {
        this(owner, target, null);
    }

    /**
     * Returns the target-specific model expected by a tab contribution.
     */
    public <T> T model(Class<T> modelType) {
        if (modelType.isInstance(model)) {
            return modelType.cast(model);
        }
        throw new IllegalArgumentException("Configuration model is not a " + modelType.getName());
    }
}
