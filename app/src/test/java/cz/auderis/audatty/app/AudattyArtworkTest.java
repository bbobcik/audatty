package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class AudattyArtworkTest {
    @ParameterizedTest
    @ValueSource(ints = {16, 20, 24, 32, 40, 48, 64, 96, 128, 256, 512, 1024})
    void providesTransparentSquareWindowIcon(int size) {
        assertThat(AudattyArtwork.windowIcons())
                .filteredOn(image -> image.getWidth(null) == size)
                .singleElement().isInstanceOfSatisfying(BufferedImage.class, image -> {
                    assertThat(image.getHeight()).isEqualTo(size);
                    assertThat(image.getRGB(0, 0) >>> 24).isZero();
                    assertThat(image.getRGB(size / 2, size / 2) >>> 24).isEqualTo(255);
                });
    }
}
