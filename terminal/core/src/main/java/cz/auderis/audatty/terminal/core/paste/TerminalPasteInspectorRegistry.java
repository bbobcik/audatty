package cz.auderis.audatty.terminal.core.paste;

import java.util.List;
import java.util.Optional;
/**
 * Provides terminal paste inspector registry behavior for terminal paste inspection code.
 */

public final class TerminalPasteInspectorRegistry {

    private final List<TerminalPasteInspector> inspectors;

    public TerminalPasteInspectorRegistry(List<TerminalPasteInspector> inspectors) {
        this.inspectors = inspectors == null || inspectors.isEmpty()
                ? List.of(new GenericTerminalPasteInspector())
                : List.copyOf(inspectors);
    }
    /**
     * Handles the defaults operation.
     */

    public static TerminalPasteInspectorRegistry defaults() {
        return new TerminalPasteInspectorRegistry(List.of(new GenericTerminalPasteInspector()));
    }
    /**
     * Handles the inspectors operation.
     */

    public List<TerminalPasteInspector> inspectors() {
        return inspectors;
    }
    /**
     * Handles the default inspector operation.
     */

    public TerminalPasteInspector defaultInspector() {
        return inspectors.getFirst();
    }
    /**
     * Handles the find by id operation.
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
     * Selects the select target.
     */

    public TerminalPasteInspector select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultInspector);
    }

}
