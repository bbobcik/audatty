package cz.auderis.audatty.app;

import com.formdev.flatlaf.FlatLightLaf;
import lombok.extern.slf4j.Slf4j;

import javax.swing.UIManager;

/**
 * Provides look and feel installer behavior for desktop application code.
 */

@Slf4j
public final class LookAndFeelInstaller {

    /**
     * Handles the install operation.
     */
    public void install() {
        log.info("Installing FlatLaf look and feel");
        if (!FlatLightLaf.setup()) {
            log.error("FlatLaf look and feel initialization failed");
            throw new IllegalStateException("FlatLaf look and feel could not be initialized");
        }
        UIManager.put("TitlePane.unifiedBackground", Boolean.TRUE);
        log.info("FlatLaf look and feel installed");
    }
}
