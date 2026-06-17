package cz.auderis.audatty.terminal.core.paste;

import java.util.List;
import java.util.Optional;

/**
 * Immutable registry of paste inspectors available to terminal UI policy.
 * <p>
 * The registry always contains at least
 * {@link GenericTerminalPasteInspector}, giving callers a deterministic
 * fallback when settings do not name a custom inspector.
 */

public record TerminalPasteInspectorRegistry(List<TerminalPasteInspector> inspectors) {

    public TerminalPasteInspectorRegistry(List<TerminalPasteInspector> inspectors) {
        this.inspectors = inspectors == null || inspectors.isEmpty()
                ? List.of(new GenericTerminalPasteInspector())
                : List.copyOf(inspectors);
    }

    /**
     * Creates a registry containing only the built-in generic inspector.
     */
    public static TerminalPasteInspectorRegistry defaults() {
        return new TerminalPasteInspectorRegistry(List.of(new GenericTerminalPasteInspector()));
    }

    /**
     * Handles the inspectors operation.
     */
    @Override
    public List<TerminalPasteInspector> inspectors() {
        return inspectors;
    }

    /**
     * Selects the preferred inspector id when available, otherwise returns the
     * default inspector.
     */
    public TerminalPasteInspector select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultInspector);
    }

    /**
     * Finds an inspector by its stable id.
     */
    public Optional<TerminalPasteInspector> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return inspectors.stream()
                         .filter(inspector -> id.equals(inspector.id()))
                         .findFirst();
    }

    /**
     * Returns the first inspector in the registry, which is guaranteed to exist.
     */
    public TerminalPasteInspector defaultInspector() {
        return inspectors.getFirst();
    }

}
