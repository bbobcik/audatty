package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.inventory.FileInventoryException;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;

final class FileInventoryPanel {
    private FileInventoryPanel() {}

    static JPanel overview(FileInventorySources.View view, Runnable refresh) {
        var content = new JPanel(new MigLayout("insets 12, fillx", "[grow,fill]", ""));
        content.add(new JLabel("File inventory"), "wrap");
        content.add(details(view), "wrap");
        var button = new JButton("Refresh");
        button.addActionListener(event -> refresh.run());
        content.add(button, "left");
        return content;
    }

    static JTextArea details(FileInventorySources.View view) {
        var lines = new ArrayList<String>();
        lines.add(switch (view.state()) {
            case FRESH -> "Current";
            case REFRESHING -> "Refreshing. Wait for the current file before opening a profile.";
            case STALE -> "Stale. Cached profiles are available for browsing. Restore the file and refresh before connecting.";
            case UNAVAILABLE -> "Unavailable. Choose a readable file and refresh.";
        });
        view.snapshot().ifPresent(snapshot -> {
            var formatter = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss z").withZone(ZoneId.systemDefault());
            lines.add("Last successful read: " + formatter.format(snapshot.loadedAt()));
            lines.add("Profiles: " + snapshot.profiles().size());
        });
        view.sourceFailure().map(FileInventoryException::getMessage).ifPresent(lines::add);
        view.cacheFailure().map(FileInventoryException::getMessage).ifPresent(lines::add);
        view.metadataWarning().ifPresent(lines::add);
        var text = new JTextArea(String.join("\n", lines), Math.clamp(lines.size() + 1, 4, 12), 44);
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        return text;
    }
}
