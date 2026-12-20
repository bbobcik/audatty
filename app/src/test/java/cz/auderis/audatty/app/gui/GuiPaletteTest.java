package cz.auderis.audatty.app.gui;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.awt.Color;
import static org.assertj.core.api.Assertions.assertThat;

class GuiPaletteTest {
    @ParameterizedTest
    @EnumSource(GuiPalette.class)
    void readableOnWorkspaceAndSelectedSurfaces(GuiPalette role) {
        for (var surface : new Color[]{Color.WHITE, GuiDefaults.TOOL_SURFACE, new Color(0xD3D3D3)}) {
            assertThat(GuiPalette.contrast(role.ink(), surface)).isGreaterThanOrEqualTo(4.5);
        }
        assertThat(role.on(new Color(0x2266AA), Color.WHITE)).isEqualTo(Color.WHITE);
    }
}
