package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SftpFileEntry;

import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.TransferHandler;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** A copy gesture within one transfer window. The transferable carries only an opaque JVM-local token. */
final class SftpDownloadDrag {
    private static final DataFlavor TOKEN = new DataFlavor(
            DataFlavor.javaJVMLocalObjectMimeType + ";class=java.lang.Object", "Audatty SFTP download");

    private final JList<SftpFileEntry> remote;
    private final Supplier<Optional<Path>> currentDirectory;
    private final BiConsumer<SftpFileEntry, Path> download;
    private Payload active;

    SftpDownloadDrag(JList<SftpFileEntry> remote, JComponent destination, Supplier<Optional<Path>> currentDirectory,
                     BiConsumer<SftpFileEntry, Path> download) {
        this.remote = remote;
        this.currentDirectory = currentDirectory;
        this.download = download;
        remote.setTransferHandler(new Source());
        destination.setTransferHandler(new Destination());
    }

    private record Payload(SftpFileEntry entry, Path directory, Object token) implements Transferable {
        @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] { TOKEN }; }
        @Override public boolean isDataFlavorSupported(DataFlavor flavor) { return TOKEN.equals(flavor); }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(flavor)) {
                throw new UnsupportedFlavorException(flavor);
            }
            return token;
        }
    }

    private final class Source extends TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public int getSourceActions(JComponent component) {
            return COPY;
        }

        @Override
        public void exportToClipboard(JComponent component, Clipboard clipboard, int action) {
            // Remote entries can only be copied by dropping within the same transfer window.
        }

        @Override
        protected Transferable createTransferable(JComponent component) {
            var entry = remote.getSelectedValue();
            active = entry == null || entry.directory() ? null
                    : currentDirectory.get().map(directory -> new Payload(entry, directory, new Object())).orElse(null);
            return active;
        }

        @Override
        protected void exportDone(JComponent source, Transferable data, int action) {
            active = null;
        }
    }

    private final class Destination extends TransferHandler {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean canImport(TransferSupport support) {
            return support.isDrop() && active != null && active.entry() == remote.getSelectedValue()
                    && support.getDropAction() == COPY && support.isDataFlavorSupported(TOKEN)
                    && currentDirectory.get().filter(active.directory()::equals).isPresent();
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            try {
                if (support.getTransferable().getTransferData(TOKEN) != active.token()) {
                    return false;
                }
            } catch (IOException | UnsupportedFlavorException exception) {
                return false;
            }
            var payload = active;
            active = null;
            download.accept(payload.entry(), payload.directory());
            return true;
        }
    }
}
