package cz.auderis.audatty.app.help.baker;

import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.Text;
import org.commonmark.parser.IncludeSourceSpans;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.text.TextContentRenderer;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Converts one Markdown topic to the HTML subset that Swing displays. */
final class TopicBaker {
    private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create());
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z]+)(?::([^}\\s]*))?}");
    private static final Set<String> RUN_TIME = Set.of("menu", "key");
    private static final Set<String> WHOLE_PARAGRAPH = Set.of("{licenses}", "{shortcuts}");

    record Topic(String html, String text, List<String> headings) {}

    private final Path directory;
    private final ImageBaker images;
    private final Map<String, String> titles;
    private final Set<String> externalSites;
    private final String licenses;
    private final Parser parser = Parser.builder().extensions(EXTENSIONS)
            .includeSourceSpans(IncludeSourceSpans.BLOCKS_AND_INLINES).build();
    private final TextContentRenderer text = TextContentRenderer.builder().extensions(EXTENSIONS).build();

    TopicBaker(Path directory, ImageBaker images, Map<String, String> titles, Set<String> externalSites, String licenses) {
        this.directory = directory;
        this.images = images;
        this.titles = titles;
        this.externalSites = externalSites;
        this.licenses = licenses;
    }

    Topic bake(String id, String title, TopicType type) throws IOException {
        Path file = directory.resolve(id + ".md");
        Node document = parser.parse(Files.readString(file));
        var pictures = new ArrayList<Image>();
        var texts = new ArrayList<Text>();
        document.accept(new AbstractVisitor() {
            @Override public void visit(HtmlBlock node) { rejectHtml(file, node); }
            @Override public void visit(HtmlInline node) { rejectHtml(file, node); }
            @Override public void visit(Image node) { pictures.add(node); }
            @Override public void visit(Text node) { texts.add(node); }

            @Override public void visit(Link node) {
                checkLink(file, node);
                visitChildren(node);
            }
        });
        for (var node : texts) resolvePlaceholders(file, node);
        checkStructure(file, document, title, type);
        var baked = new HashMap<String, ImageBaker.Baked>();
        for (var node : pictures) baked.put(node.getDestination(), images.bake(file, line(node), node.getDestination()));

        String html = html(document, baked);
        var headings = sections(document).stream().map(this::plain).toList();
        prepareText(document, baked);
        return new Topic(html, plain(document), headings);
    }

    private void checkLink(Path file, Link link) {
        URI target;
        try {
            target = URI.create(link.getDestination());
        } catch (IllegalArgumentException invalid) {
            target = URI.create("");
        }
        if (!"https".equals(target.getScheme()) || target.getHost() == null || !externalSites.contains(target.getHost())) {
            throw new HelpSourceException(file, line(link), "Link to a topic with {topic:id}, or to an https page of a site in "
                    + "externalSites, not to \"" + link.getDestination() + "\".");
        }
    }

    /** Replaces topic references with links and rejects unknown placeholders. The application resolves the others. */
    private void resolvePlaceholders(Path file, Text node) {
        String literal = node.getLiteral();
        if (WHOLE_PARAGRAPH.contains(literal) && node.getParent() instanceof Paragraph paragraph
                && paragraph.getFirstChild() == paragraph.getLastChild()) return;
        int line = line(node);
        var matcher = PLACEHOLDER.matcher(literal);
        int end = 0;
        while (matcher.find()) {
            String argument = matcher.group(2) == null ? "" : matcher.group(2);
            if (RUN_TIME.contains(matcher.group(1)) && argument.matches("[a-z]+(\\.[a-zA-Z0-9-]+)+")) continue;
            if (!matcher.group(1).equals("topic")) {
                throw new HelpSourceException(file, line, "The placeholder " + matcher.group() + " is unknown or misplaced.");
            }
            if (!titles.containsKey(argument)) {
                throw new HelpSourceException(file, line, "The topic " + argument + " does not exist.");
            }
            node.insertBefore(new Text(literal.substring(end, matcher.start())));
            var link = new Link("help:" + argument, null);
            link.appendChild(new Text(titles.get(argument)));
            node.insertBefore(link);
            end = matcher.end();
        }
        node.setLiteral(literal.substring(end));
    }

    private void checkStructure(Path file, Node document, String title, TopicType type) {
        if (!(document.getFirstChild() instanceof Heading first) || first.getLevel() != 1 || !plain(first).equals(title)) {
            throw new HelpSourceException(file, 1, "Start the topic with the catalog title \"" + title + "\" as its heading.");
        }
        if (!(first.getNext() instanceof Paragraph)) {
            throw new HelpSourceException(file, line(first), "Follow the title with a paragraph that says what the topic is for.");
        }
        var sections = sections(document);
        int next = 0;
        for (String required : type.sections()) {
            while (next < sections.size() && !plain(sections.get(next)).equals(required)) next++;
            if (next == sections.size()) {
                throw new HelpSourceException(file, 1, "A " + type.label() + " topic needs the sections "
                        + String.join(", ", type.sections()) + " in this order. Add or move \"" + required + "\".");
            }
            var section = sections.get(next++);
            if (required.equals(type.steps()) && !hasSteps(section)) {
                throw new HelpSourceException(file, line(section), "Write \"" + required + "\" as a numbered list.");
            }
        }
    }

    private static boolean hasSteps(Heading section) {
        for (Node node = section.getNext(); node != null && !(node instanceof Heading); node = node.getNext()) {
            if (node instanceof OrderedList) return true;
        }
        return false;
    }

    private static List<Heading> sections(Node document) {
        var sections = new ArrayList<Heading>();
        for (Node node = document.getFirstChild(); node != null; node = node.getNext()) {
            if (node instanceof Heading heading && heading.getLevel() > 1) sections.add(heading);
        }
        return sections;
    }

    private String plain(Node node) { return text.render(node).strip(); }

    private String html(Node document, Map<String, ImageBaker.Baked> images) {
        var renderer = HtmlRenderer.builder().extensions(EXTENSIONS).escapeHtml(true)
                .attributeProviderFactory(context -> (node, tag, attributes) -> {
                    if (node instanceof Image image) {
                        var baked = images.get(image.getDestination());
                        attributes.put("src", baked.source());
                        attributes.put("alt", baked.alt());
                        attributes.put("width", Integer.toString(baked.width()));
                        attributes.put("height", Integer.toString(baked.height()));
                        attributes.put("border", "0");
                    } else if (node instanceof TableBlock && tag.equals("table")) {
                        attributes.put("border", "0");
                        attributes.put("cellspacing", "0");
                        attributes.put("cellpadding", "6");
                    }
                }).build();
        // Swing's HTML 3.2 parser has no table sections. Topic text cannot contain these tags because it is escaped.
        String body = renderer.render(document).replaceAll("</?(thead|tbody)>\n?", "").replace("<p>{licenses}</p>\n", licenses);
        for (var image : images.values()) {
            if (image.fullSource() == null) continue;
            body = body.replaceAll("<img src=\"" + Pattern.quote(image.source()) + "\"[^>]*>",
                    "<a href=\"image:" + image.fullSource() + "\">$0</a>");
        }
        return "<html><body>\n" + body + "</body></html>\n";
    }

    /** Search finds an image by its description and a link by its text, not by their addresses. */
    private static void prepareText(Node document, Map<String, ImageBaker.Baked> images) {
        document.accept(new AbstractVisitor() {
            // Search has no use for the names of commands that are known only at run time.
            @Override public void visit(Text node) { node.setLiteral(PLACEHOLDER.matcher(node.getLiteral()).replaceAll("")); }

            @Override public void visit(Image node) {
                node.insertBefore(new Text(images.get(node.getDestination()).alt()));
                node.unlink();
            }

            @Override public void visit(Link node) {
                visitChildren(node);
                while (node.getFirstChild() != null) node.insertBefore(node.getFirstChild());
                node.unlink();
            }
        });
    }

    private static void rejectHtml(Path file, Node node) {
        throw new HelpSourceException(file, line(node), "Use Markdown instead of raw HTML.");
    }

    private static int line(Node node) {
        for (Node current = node; current != null; current = current.getParent()) {
            if (!current.getSourceSpans().isEmpty()) return current.getSourceSpans().getFirst().getLineIndex() + 1;
        }
        return 1;
    }
}
