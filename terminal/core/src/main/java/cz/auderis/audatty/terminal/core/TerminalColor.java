package cz.auderis.audatty.terminal.core;

/**
 * Defines the contract for terminal color integrations in terminal core code.
 */

public sealed interface TerminalColor permits TerminalColor.Default, TerminalColor.Indexed, TerminalColor.Rgb {

    static TerminalColor defaults() {
        return new Default();
    }

    static TerminalColor indexed(int index) {
        return new Indexed(index);
    }

    static TerminalColor rgb(int red, int green, int blue) {
        return new Rgb(red, green, blue);
    }

    /**
     * Carries default data across terminal core boundaries.
     */
    record Default() implements TerminalColor {
    }

    /**
     * Carries indexed data across terminal core boundaries.
     */
    record Indexed(int index) implements TerminalColor {
        public Indexed {
            if (index < 0 || index > 255) {
                throw new IllegalArgumentException("Indexed terminal color must be between 0 and 255");
            }
        }
    }

    /**
     * Carries rgb data across terminal core boundaries.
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
