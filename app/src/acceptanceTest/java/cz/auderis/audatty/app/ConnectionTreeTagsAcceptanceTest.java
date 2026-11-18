package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ConnectionTreeTagsAcceptanceTest {
    @TempDir Path home;

    @Test
    void sizesTheSelectedConnectionImmediatelyAndShowsEachTagAfterItsName() throws Exception {
        var directory = Files.createDirectories(home.resolve(".audatty"));
        Files.writeString(directory.resolve("settings.json"), """
                {"applicationName":"Audatty fixture","lastPort":22,"configurationTree":{"version":2,"sources":[
                  {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                    "rootGroup":{"id":"root","name":"Connections","servers":[
                      {"id":"gateway","name":"Gateway","host":"gateway.example.test","port":22}]}}],
                  "organization":{"tags":[
                    {"id":"review","label":"Production deployment approved","color":"teal"},
                    {"id":"investigation","label":"Incident review needed","color":"orange"}]}}}
                """);
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new AssertionError("Editing tags must not open a session");
        })) {
            var tree = app.factory.connectionTree;
            app.select(app.profile("gateway"));
            var path = edt(tree::getSelectionPath);
            var untagged = edt(() -> tree.getPathBounds(path));

            editTag(app, "Production deployment approved", "Assign");
            var tagged = edt(() -> tree.getPathBounds(path));
            assertThat(tagged.width).isGreaterThan(untagged.width);
            assertThat(edt(() -> tagTips(tree, untagged, tagged))).containsExactly("Tag: Production deployment approved");

            editTag(app, "Incident review needed", "Assign");
            var both = edt(() -> tree.getPathBounds(path));
            assertThat(both.width).isGreaterThan(tagged.width);
            assertThat(edt(() -> tagTips(tree, untagged, both)))
                    .containsExactly("Tag: Production deployment approved", "Tag: Incident review needed");
            assertThat(edt(() -> paintedTagColors(tree, untagged, both))).containsSubsequence(
                    new Color(181, 230, 225).getRGB(), new Color(255, 213, 169).getRGB());

            editTag(app, "Production deployment approved", "Remove");
            var remaining = edt(() -> tree.getPathBounds(path));
            assertThat(remaining.width).isEqualTo(tagged.width);
            assertThat(edt(() -> tagTips(tree, untagged, remaining))).containsExactly("Tag: Incident review needed");
            assertThat(edt(tree::getSelectionPath)).isEqualTo(path);
        }
    }

    private static void editTag(GuiWorkspaceFixture app, String label, String action) throws Exception {
        var complete = new FutureTask<Void>(() -> {
            menuItem(app.frame, "Edit Selected Tags…").doClick(0);
            return null;
        });
        SwingUtilities.invokeLater(complete);
        var dialog = app.dialog("Edit Tags");
        edt(() -> {
            var choices = children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).findFirst().orElseThrow();
            int index = IntStream.range(0, choices.getItemCount()).filter(i -> label.equals(choices.getItemAt(i).toString()))
                    .findFirst().orElseThrow();
            choices.setSelectedIndex(index);
        });
        app.answer(dialog, action);
        complete.get(5, TimeUnit.SECONDS);
    }

    private static List<String> tagTips(JTree tree, Rectangle untagged, Rectangle tagged) {
        return IntStream.range(untagged.x + untagged.width, tagged.x + tagged.width)
                .mapToObj(x -> tree.getToolTipText(new MouseEvent(tree, MouseEvent.MOUSE_MOVED, 0, 0, x,
                        tagged.y + tagged.height / 2, 0, false)))
                .filter(tip -> tip != null && tip.startsWith("Tag: ")).distinct().toList();
    }

    private static List<Integer> paintedTagColors(JTree tree, Rectangle untagged, Rectangle tagged) {
        var image = new BufferedImage(tagged.width, tagged.height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.translate(-tagged.x, -tagged.y);
            tree.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return IntStream.range(untagged.width, tagged.width).map(x -> image.getRGB(x, tagged.height / 2))
                .boxed().toList();
    }
}
