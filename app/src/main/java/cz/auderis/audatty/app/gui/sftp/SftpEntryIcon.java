package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpFileEntry;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Locale;

enum SftpEntryIcon implements Icon {
    FOLDER("Folder", 0xB47A24), LINK("Symbolic link", 0x377BB0), SPECIAL("Special file", 0x9363AB),
    CONFIG("Configuration file", 0xC57829), SOURCE("Source file", 0x7462CE),
    TEXT("Text file", 0x3976C4), DOCUMENT("Document", 0xBC5149), IMAGE("Image", 0x218780),
    MEDIA("Media", 0xA35397), ARCHIVE("Archive", 0x8557A7), EXECUTABLE("Executable", 0x42864B),
    FILE("File", 0x79838C);

    private final String description;
    private final Color color;

    SftpEntryIcon(String description, int rgb) {
        this.description = description;
        color = new Color(rgb);
    }

    static SftpEntryIcon forEntry(SftpFileEntry entry) {
        return switch (entry.kind()) {
            case DIRECTORY -> FOLDER;
            case SYMLINK -> LINK;
            case OTHER -> SPECIAL;
            case REGULAR -> regular(entry);
        };
    }

    private static SftpEntryIcon regular(SftpFileEntry entry) {
        String name = entry.name().toLowerCase(Locale.ROOT);
        return switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "conf", "cfg", "ini", "toml", "json", "yaml", "yml", "xml", "properties", "env",
                    "gitconfig", "editorconfig", "cnf" -> CONFIG;
            case "java", "kt", "c", "cpp", "h", "rs", "go", "py", "js", "ts", "sql",
                    "sh", "bash", "zsh", "fish", "ps1", "html", "css", "gradle", "makefile", "dockerfile" -> SOURCE;
            case "txt", "md", "log", "csv", "tsv", "rst", "adoc" -> TEXT;
            case "pdf", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ppt", "pptx" -> DOCUMENT;
            case "png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico", "tif", "tiff" -> IMAGE;
            case "mp3", "wav", "flac", "ogg", "mp4", "mkv", "avi", "mov", "webm" -> MEDIA;
            case "zip", "tar", "gz", "tgz", "xz", "bz2", "zst", "7z", "rar", "jar", "deb", "rpm" -> ARCHIVE;
            case "exe", "com", "msi", "appimage", "bat", "cmd" -> EXECUTABLE;
            default -> entry.permissions() != null && (entry.permissions() & 0111) != 0 ? EXECUTABLE : FILE;
        };
    }

    String description() { return description; }

    @Override public int getIconWidth() { return 16; }

    @Override public int getIconHeight() { return 16; }

    @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
        var canvas = (Graphics2D) graphics.create();
        try {
            canvas.translate(x, y);
            canvas.setColor(color);
            canvas.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            switch (this) {
                case FOLDER -> canvas.drawPolygon(new int[]{1, 1, 5, 7, 14, 14},
                        new int[]{13, 4, 4, 6, 6, 13}, 6);
                case LINK -> {
                    canvas.drawRoundRect(2, 7, 7, 6, 4, 4);
                    canvas.drawRoundRect(7, 3, 7, 6, 4, 4);
                    canvas.drawLine(6, 10, 10, 6);
                }
                case SPECIAL -> {
                    canvas.drawPolygon(new int[]{8, 14, 8, 2}, new int[]{2, 8, 14, 8}, 4);
                    canvas.fillOval(7, 7, 2, 2);
                }
                default -> {
                    canvas.drawPolygon(new int[]{3, 9, 13, 13, 3}, new int[]{2, 2, 6, 14, 14}, 5);
                    canvas.drawPolyline(new int[]{9, 9, 13}, new int[]{2, 6, 6}, 3);
                    paintFileMark(canvas);
                }
            }
        } finally {
            canvas.dispose();
        }
    }

    private void paintFileMark(Graphics2D canvas) {
        switch (this) {
            case IMAGE -> canvas.drawPolyline(new int[]{5, 8, 11}, new int[]{12, 8, 12}, 3);
            case EXECUTABLE, MEDIA -> canvas.fillPolygon(new int[]{6, 6, 10}, new int[]{7, 12, 10}, 3);
            case ARCHIVE -> {
                canvas.drawLine(7, 4, 7, 9);
                canvas.drawRect(7, 10, 2, 2);
            }
            case CONFIG -> {
                canvas.drawLine(5, 8, 11, 8);
                canvas.drawLine(5, 11, 11, 11);
                canvas.drawLine(7, 7, 7, 9);
                canvas.drawLine(9, 10, 9, 12);
            }
            case SOURCE -> canvas.drawPolyline(new int[]{7, 5, 7, 9, 11, 9},
                    new int[]{8, 10, 12, 8, 10, 12}, 6);
            case TEXT, DOCUMENT -> {
                canvas.drawLine(5, 8, 11, 8);
                canvas.drawLine(5, 11, 10, 11);
            }
            default -> { }
        }
    }
}
