package cz.auderis.audatty.terminal.core;

/**
 * Terminal color token used by parsed SGR state and renderers.
 * <p>
 * A color can be the terminal default, an indexed xterm color, or an explicit
 * 24-bit RGB value.
 * The core stores the token form so renderers can resolve default and indexed
 * colors against their active theme.
 */

public sealed interface TerminalColor permits TerminalColor.Default, TerminalColor.Indexed, TerminalColor.Rgb {

    /**
     * Returns the terminal default-color token.
     *
     * @return default color token
     */
    static TerminalColor defaults() {
        return new Default();
    }

    /**
     * Creates an xterm indexed-color token.
     *
     * @param index color-table index from {@code 0} through {@code 255}
     * @return indexed color token
     */
    static TerminalColor indexed(int index) {
        return new Indexed(index);
    }

    /**
     * Creates a 24-bit RGB color token.
     *
     * @param red red component from {@code 0} through {@code 255}
     * @param green green component from {@code 0} through {@code 255}
     * @param blue blue component from {@code 0} through {@code 255}
     * @return RGB color token
     */
    static TerminalColor rgb(int red, int green, int blue) {
        return new Rgb(red, green, blue);
    }

    /**
     * Carries default data across terminal core boundaries.
     */
    record Default() implements TerminalColor {
    }

    /**
     * Indexed xterm color-table value.
     *
     * @param index color-table index from {@code 0} through {@code 255}
     */
    record Indexed(int index) implements TerminalColor {
        public Indexed {
            if (index < 0 || index > 255) {
                throw new IllegalArgumentException("Indexed terminal color must be between 0 and 255");
            }
        }
    }

    /**
     * Explicit 24-bit color value.
     *
     * @param red red component from {@code 0} through {@code 255}
     * @param green green component from {@code 0} through {@code 255}
     * @param blue blue component from {@code 0} through {@code 255}
     */
    record Rgb(int red, int green, int blue) implements TerminalColor {
        public Rgb {
            validateComponent("red", red);
            validateComponent("green", green);
            validateComponent("blue", blue);
        }

        private static void validateComponent(String name, int value) {
            if (value < 0 || value > 255) {
                throw new IllegalArgumentException("RGB " + name + " component must be between 0 and 255");
            }
        }
    }
}
