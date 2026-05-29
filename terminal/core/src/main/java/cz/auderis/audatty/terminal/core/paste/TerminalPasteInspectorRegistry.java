package cz.auderis.audatty.terminal.core.paste;

import java.util.List;
import java.util.Optional;

public final class TerminalPasteInspectorRegistry {

    private final List<TerminalPasteInspector> inspectors;

    public TerminalPasteInspectorRegistry(List<TerminalPasteInspector> inspectors) {
        this.inspectors = inspectors == null || inspectors.isEmpty()
                ? List.of(new GenericTerminalPasteInspector())
                : List.copyOf(inspectors);
    }

    public static TerminalPasteInspectorRegistry defaults() {
        return new TerminalPasteInspectorRegistry(List.of(new GenericTerminalPasteInspector()));
    }

    public List<TerminalPasteInspector> inspectors() {
        return inspectors;
    }

    public TerminalPasteInspector defaultInspector() {
        return inspectors.getFirst();
    }

    public Optional<TerminalPasteInspector> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return inspectors.stream()
                .filter(inspector -> id.equals(inspector.id()))
                .findFirst();
    }

    public TerminalPasteInspector select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultInspector);
    }

}
