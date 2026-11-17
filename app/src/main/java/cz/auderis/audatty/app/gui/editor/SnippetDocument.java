package cz.auderis.audatty.app.gui.editor;

import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.PlainDocument;
import javax.swing.undo.AbstractUndoableEdit;
import javax.swing.undo.UndoManager;
import java.util.ArrayList;
import java.util.List;

/** Swing edits LF-delimited lines, while the editor retains each original line ending. */
final class SnippetDocument extends PlainDocument {
    private static final long serialVersionUID = 1L;
    private final transient List<String> endings = new ArrayList<>();
    private final transient UndoManager history = new UndoManager();
    private final transient Runnable changed;
    private boolean exact;
    private boolean record = true;

    SnippetDocument(Runnable changed) {
        this.changed = changed;
        setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass bypass, int offset, String text, AttributeSet attributes)
                    throws BadLocationException {
                replace(bypass, offset, 0, text, attributes);
            }

            @Override
            public void remove(FilterBypass bypass, int offset, int length) throws BadLocationException {
                replace(bypass, offset, length, "", null);
            }

            @Override
            public void replace(FilterBypass bypass, int offset, int length, String text, AttributeSet attributes)
                    throws BadLocationException {
                var inserted = SnippetText.split(text == null ? "" : text);
                List<String> replacements = inserted.endings();
                if (!exact && replacements.contains("\n")) {
                    String preferred = "\n".equals(text) ? typedEnding(offset, length) : preferredEnding();
                    replacements.replaceAll(ending -> "\n".equals(ending) ? preferred : ending);
                }
                String after = materialize(inserted.normalized(), replacements, 0);
                int end = offset + length;
                // Reparse a seam that becomes CRLF when an intervening character is removed.
                if (after.isEmpty()) {
                    if (endingAt(offset - 1, "\r") && endingAt(end, "\n")) {
                        offset--;
                        length += 2;
                        after = "\r\n";
                    }
                } else {
                    if (after.startsWith("\n") && endingAt(offset - 1, "\r")) {
                        offset--;
                        length++;
                        after = "\r" + after;
                    }
                    if (after.endsWith("\r") && endingAt(end, "\n")) {
                        length++;
                        after += "\n";
                    }
                }
                String before = exactText(offset, length);
                if (before.equals(after)) return;
                if (!replacements.isEmpty() || after.length() != inserted.normalized().length()) {
                    inserted = SnippetText.split(after);
                    replacements = inserted.endings();
                }
                int first = lineAt(offset);
                endings.subList(first, lineAt(offset + length)).clear();
                endings.addAll(first, replacements);
                bypass.replace(offset, length, inserted.normalized(), attributes);
                if (record) history.addEdit(new Replacement(offset, length, inserted.normalized().length(), before, after));
                changed.run();
            }
        });
    }

    String preferredEnding() {
        return SnippetText.preferredEnding(endings);
    }

    int lineAt(int offset) {
        return getDefaultRootElement().getElementIndex(offset);
    }

    private boolean endingAt(int offset, String ending) {
        return offset >= 0 && offset < getLength() && ending.equals(exactText(offset, 1));
    }

    private String typedEnding(int offset, int length) {
        String preferred = preferredEnding();
        if ("\n".equals(preferred) && endingAt(offset - 1, "\r")
                || "\r".equals(preferred) && endingAt(offset + length, "\n")) {
            return "\r\n";
        }
        return preferred;
    }

    String exactText(int offset, int length) {
        try {
            return materialize(getText(offset, length), endings, lineAt(offset));
        } catch (BadLocationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    void load(String text) {
        replaceExact(0, getLength(), text, false);
        history.discardAllEdits();
    }

    void replaceExact(int offset, int length, String value) {
        replaceExact(offset, length, value, true);
    }

    private void replaceExact(int offset, int length, String value, boolean recordEdit) {
        exact = true;
        record = recordEdit;
        try {
            replace(offset, length, value, null);
        } catch (BadLocationException failure) {
            throw new IllegalStateException(failure);
        } finally {
            exact = false;
            record = true;
        }
    }

    private static String materialize(String normalized, List<String> endings, int first) {
        int newline = normalized.indexOf('\n');
        if (newline < 0) return normalized;
        var text = new StringBuilder(normalized.length());
        int start = 0;
        do {
            text.append(normalized, start, newline).append(endings.get(first++));
            start = newline + 1;
            newline = normalized.indexOf('\n', start);
        } while (newline >= 0);
        return text.append(normalized, start, normalized.length()).toString();
    }

    void undo() {
        if (history.canUndo()) history.undo();
    }

    void redo() {
        if (history.canRedo()) history.redo();
    }

    private final class Replacement extends AbstractUndoableEdit {
        private static final long serialVersionUID = 1L;
        private final int offset;
        private final int beforeLength;
        private final int afterLength;
        private final String before;
        private final String after;

        private Replacement(int offset, int beforeLength, int afterLength, String before, String after) {
            this.offset = offset;
            this.beforeLength = beforeLength;
            this.afterLength = afterLength;
            this.before = before;
            this.after = after;
        }

        @Override
        public void undo() {
            super.undo();
            replaceExact(offset, afterLength, before, false);
        }

        @Override
        public void redo() {
            super.redo();
            replaceExact(offset, beforeLength, after, false);
        }
    }
}
