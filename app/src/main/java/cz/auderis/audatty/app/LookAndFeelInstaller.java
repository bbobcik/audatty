package cz.auderis.audatty.app;

import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.UIManager;

public final class LookAndFeelInstaller {

    public void install() {
        if (!FlatLightLaf.setup()) {
            throw new IllegalStateException("FlatLaf look and feel could not be initialized");
        }
        UIManager.put("TitlePane.unifiedBackground", Boolean.TRUE);
    }
}
