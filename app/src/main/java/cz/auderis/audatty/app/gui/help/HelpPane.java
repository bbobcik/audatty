package cz.auderis.audatty.app.gui.help;

import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.help.HelpLibrary;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JEditorPane;
import javax.swing.KeyStroke;
import javax.swing.UIManager;
import javax.swing.event.HyperlinkEvent;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Element;
import javax.swing.text.ElementIterator;
import javax.swing.text.StyleConstants;
import javax.swing.text.View;
import javax.swing.text.ViewFactory;
import javax.swing.text.html.HTML;
import javax.swing.text.html.HTMLDocument;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.ImageView;
import javax.swing.text.html.StyleSheet;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BaseMultiResolutionImage;
import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Shows one baked help page and reports the links that the user opens. */
final class HelpPane extends JEditorPane {
    private static final long serialVersionUID = 1L;
    private static final int[] IMAGE_SCALES = {100, 125, 150, 200};
    private static final Pattern IMAGE = Pattern.compile("<img src=\"(img/[a-z0-9-]+\\.png)\"");
    private static final Color MATCH = new Color(0xFFE28A);

    private record Link(int start, int end, String target) {}

    private final transient HelpLibrary library;
    private final transient Consumer<String> onLink;
    private transient List<Link> links = List.of();
    private float fontScale = 1;

    HelpPane(HelpLibrary library, Consumer<String> onLink) {
        this.library = library;
        this.onLink = onLink;
        setEditable(false);
        setBackground(Color.WHITE);
        // The caret stays invisible in a read-only pane, but selection and copying work.
        putClientProperty(HONOR_DISPLAY_PROPERTIES, true);
        addHyperlinkListener(event -> {
            if (event.getEventType() == HyperlinkEvent.EventType.ACTIVATED) onLink.accept(event.getDescription());
        });
        setFocusTraversalKeysEnabled(false);
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0), "help-next-link", () -> moveToLink(1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_TAB, KeyEvent.SHIFT_DOWN_MASK), "help-previous-link", () -> moveToLink(-1));
        bind(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "help-open-link", this::openSelectedLink);
    }

    private void bind(KeyStroke key, String name, Runnable operation) {
        getInputMap(JComponent.WHEN_FOCUSED).put(key, name);
        getActionMap().put(name, new AbstractAction() {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent event) { operation.run(); }
        });
    }

    void setFontScale(float scale) { fontScale = scale; }

    void show(String title, String html) throws IOException {
        var kit = new Kit(fontScale);
        var document = (HTMLDocument) kit.createDefaultDocument();
        document.setBase(library.base());
        document.setAsynchronousLoadPriority(-1);
        document.putProperty("imageCache", images(html));
        try {
            kit.read(new StringReader(html), document, 0);
        } catch (BadLocationException impossible) {
            throw new IOException("The help page could not be read", impossible);
        }
        setEditorKit(kit);
        setDocument(document);
        setCaretPosition(0);
        links = links(document);
        getAccessibleContext().setAccessibleName(title);
    }

    /** Every image comes from the application resources, so a page never loads anything else. */
    private Hashtable<URL, Image> images(String html) throws IOException {
        var cache = new Hashtable<URL, Image>();
        String root = library.base().toString().replaceFirst("[^/]*$", "");
        var matcher = IMAGE.matcher(html);
        while (matcher.find()) {
            cache.put(URI.create(root + matcher.group(1)).toURL(), image(library, matcher.group(1)));
        }
        return cache;
    }

    static Image image(HelpLibrary library, String source) throws IOException {
        var variants = new ArrayList<Image>();
        for (int scale : IMAGE_SCALES) {
            URL address = library.image(source, scale);
            if (address == null) throw new IOException("A help image is missing");
            variants.add(ImageIO.read(address));
        }
        return new BaseMultiResolutionImage(variants.toArray(Image[]::new));
    }

    private static List<Link> links(HTMLDocument document) {
        var found = new ArrayList<Link>();
        var iterator = new ElementIterator(document);
        for (Element element = iterator.next(); element != null; element = iterator.next()) {
            if (!element.isLeaf() || !(element.getAttributes().getAttribute(HTML.Tag.A) instanceof AttributeSet anchor)
                    || !(anchor.getAttribute(HTML.Attribute.HREF) instanceof String target)) continue;
            var last = found.isEmpty() ? null : found.getLast();
            if (last != null && last.end() == element.getStartOffset() && last.target().equals(target)) {
                found.set(found.size() - 1, new Link(last.start(), element.getEndOffset(), target));
            } else {
                found.add(new Link(element.getStartOffset(), element.getEndOffset(), target));
            }
        }
        return List.copyOf(found);
    }

    /** Selects the next link from the current selection, and leaves the pane after the last one. */
    private void moveToLink(int direction) {
        int position = getSelectionStart();
        boolean selected = links.stream().anyMatch(link -> link.start() == position && link.end() == getSelectionEnd());
        var candidates = direction > 0
                ? links.stream().filter(link -> selected ? link.start() > position : link.start() >= position).toList()
                : links.reversed().stream().filter(link -> link.start() < position).toList();
        if (candidates.isEmpty()) {
            if (direction > 0) transferFocus();
            else transferFocusBackward();
            return;
        }
        var next = candidates.getFirst();
        select(next.start(), next.end());
        reveal(next.start());
    }

    private void openSelectedLink() {
        links.stream().filter(link -> link.start() == getSelectionStart() && link.end() == getSelectionEnd()).findFirst()
                .ifPresent(link -> onLink.accept(link.target()));
    }

    /** Marks all matches, selects the next one after the current selection, and returns the number of matches. */
    int find(String query, boolean forward) {
        getHighlighter().removeAllHighlights();
        if (query.isBlank()) return 0;
        String text;
        try {
            text = getDocument().getText(0, getDocument().getLength()).toLowerCase(Locale.ROOT);
        } catch (BadLocationException impossible) {
            return 0;
        }
        String wanted = query.toLowerCase(Locale.ROOT);
        var matches = new ArrayList<Integer>();
        for (int at = text.indexOf(wanted); at >= 0; at = text.indexOf(wanted, at + wanted.length())) matches.add(at);
        if (matches.isEmpty()) return 0;
        int from = getSelectionStart();
        int target = forward
                ? matches.stream().filter(at -> at > from || at == from && getSelectionEnd() == from).findFirst().orElse(matches.getFirst())
                : matches.reversed().stream().filter(at -> at < from).findFirst().orElse(matches.getLast());
        try {
            for (int at : matches) {
                getHighlighter().addHighlight(at, at + wanted.length(), new DefaultHighlighter.DefaultHighlightPainter(MATCH));
            }
        } catch (BadLocationException impossible) {
            return 0;
        }
        select(target, target + wanted.length());
        reveal(target);
        return matches.size();
    }

    void clearMatches() { getHighlighter().removeAllHighlights(); }

    private void reveal(int position) {
        try {
            var place = modelToView2D(position);
            if (place != null) scrollRectToVisible(new Rectangle((int) place.getX(), (int) place.getY() - 40, 1, 100));
        } catch (BadLocationException ignored) {
            // The document changed while the page was closing, so there is nothing to show.
        }
    }

    /** Shrinks an image that is wider than the page. Selecting the image opens it in full size. */
    private static final class FittingImage extends ImageView {
        /** The margins of the page body, and a little more for rounding. */
        private static final int MARGINS = 44;
        private static final int SMALLEST = 120;

        FittingImage(Element element) { super(element); }

        private double fit() {
            var page = getContainer();
            float width = super.getPreferredSpan(X_AXIS);
            if (page == null || page.getWidth() == 0 || width <= 0) return 1;
            return Math.min(1, Math.max(SMALLEST, page.getWidth() - MARGINS) / (double) width);
        }

        @Override public float getPreferredSpan(int axis) { return (float) (super.getPreferredSpan(axis) * fit()); }

        @Override public float getMinimumSpan(int axis) {
            return axis == X_AXIS ? Math.min(SMALLEST, super.getPreferredSpan(axis)) : getPreferredSpan(axis);
        }

        @Override public void paint(Graphics graphics, Shape allocation) {
            double fit = fit();
            if (fit == 1) {
                super.paint(graphics, allocation);
                return;
            }
            var place = allocation.getBounds();
            var scaled = (Graphics2D) graphics.create();
            scaled.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            scaled.translate(place.x, place.y);
            scaled.scale(fit, fit);
            super.paint(scaled, new Rectangle(0, 0, (int) super.getPreferredSpan(X_AXIS), (int) super.getPreferredSpan(Y_AXIS)));
            scaled.dispose();
        }
    }

    /** Keeps the help styles apart from other HTML in the application, which shares the toolkit's default sheet. */
    private static final class Kit extends HTMLEditorKit {
        private static final long serialVersionUID = 1L;
        private final transient StyleSheet styles = new StyleSheet();

        Kit(float scale) {
            styles.addStyleSheet(super.getStyleSheet());
            Font font = UIManager.getFont("Label.font");
            int size = Math.round(font.getSize2D() * scale);
            String ink = hex(GuiPalette.BODY.ink());
            styles.addRule("body { font-family: '" + font.getFamily() + "'; font-size: " + size + "pt; margin: 16px 20px 24px 20px; color: "
                    + ink + "; background-color: #ffffff }");
            styles.addRule("h1 { font-size: " + Math.round(size * 1.6f) + "pt; margin-top: 0px; margin-bottom: 8px }");
            styles.addRule("h2 { font-size: " + Math.round(size * 1.2f) + "pt; margin-top: 18px; margin-bottom: 4px }");
            styles.addRule("p { margin-top: 6px; margin-bottom: 6px }");
            styles.addRule("li { margin-top: 3px; margin-bottom: 3px }");
            styles.addRule("th { text-align: left; background-color: #eaf0f6 }");
            styles.addRule("td { border-bottom-width: 1px; border-bottom-style: solid; border-bottom-color: #d2dde9 }");
            styles.addRule("code, pre { font-family: Monospaced; font-size: " + size + "pt }");
            styles.addRule("a { color: " + hex(GuiPalette.ACTION.ink()) + " }");
        }

        @Override public StyleSheet getStyleSheet() { return styles; }

        @Override public ViewFactory getViewFactory() {
            return new HTMLFactory() {
                @Override public View create(Element element) {
                    return element.getAttributes().getAttribute(StyleConstants.NameAttribute) == HTML.Tag.IMG
                            ? new FittingImage(element) : super.create(element);
                }
            };
        }

        private static String hex(Color color) { return String.format("#%06x", color.getRGB() & 0xFFFFFF); }
    }
}
