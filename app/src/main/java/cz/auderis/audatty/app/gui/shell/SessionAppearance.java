package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiPalette;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.UIManager;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Font;

/** The local environment label and application perimeter for a session. */
public record SessionAppearance(String environmentText, boolean production) {
    private static final int PERIMETER = 2;
    private static final Color PRODUCTION_BORDER = GuiPalette.PRODUCTION.ink();
    private static final Color PRODUCTION_BADGE = GuiPalette.PRODUCTION.ink();

    public String accessibleEnvironment() {
        return production ? "Production" : environmentText;
    }

    public Border perimeter() {
        return production ? BorderFactory.createLineBorder(PRODUCTION_BORDER, PERIMETER)
                : BorderFactory.createEmptyBorder(PERIMETER, PERIMETER, PERIMETER, PERIMETER);
    }

    public void applyToBadge(JLabel badge) {
        badge.setVisible(!environmentText.isBlank());
        badge.setText(environmentText);
        badge.setOpaque(production);
        badge.setForeground(production ? Color.WHITE : UIManager.getColor("Label.foreground"));
        badge.setBackground(production ? PRODUCTION_BADGE : UIManager.getColor("Panel.background"));
        badge.setFont(badge.getFont().deriveFont(Font.BOLD));
        badge.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        badge.getAccessibleContext().setAccessibleName(accessibleEnvironment());
    }
}
