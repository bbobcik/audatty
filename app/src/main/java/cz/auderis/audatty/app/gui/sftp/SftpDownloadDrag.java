package cz.auderis.audatty.app.gui.sftp;

import javax.swing.JComponent;
import javax.swing.TransferHandler;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A copy gesture within one transfer window. The transferable carries only an opaque JVM-local token. */
final class SftpDownloadDrag<R> {
    private static final DataFlavor TOKEN = new DataFlavor(
            DataFlavor.javaJVMLocalObjectMimeType + ";class=java.lang.Object", "Audatty SFTP download");

    private final Supplier<Optional<R>> currentRequest;
    private final Consumer<R> download;
    private Payload<R> active;

    SftpDownloadDrag(JComponent remote, JComponent destination, Supplier<Optional<R>> currentRequest, Consumer<R> download) {
        this.currentRequest = currentRequest;
        this.download = download;
        remote.setTransferHandler(new Source());
        destination.setTransferHandler(new Destination());
    }

    private record Payload<R>(R request, Object token) implements Transferable {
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

    Transferable beginDrag() {
        active = currentRequest.get().map(request -> new Payload<>(request, new Object())).orElse(null);
        return active;
    }

    private boolean canDrop() {
        return active != null && currentRequest.get().filter(active.request()::equals).isPresent();
    }

    boolean drop(Transferable transferable) {
        if (!canDrop() || !transferable.isDataFlavorSupported(TOKEN)) return false;
        try {
            if (transferable.getTransferData(TOKEN) != active.token()) return false;
        } catch (IOException | UnsupportedFlavorException exception) {
            return false;
        }
        var request = active.request();
        active = null;
        download.accept(request);
        return true;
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
            return beginDrag();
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
            return support.isDrop() && support.getDropAction() == COPY && support.isDataFlavorSupported(TOKEN)
                    && canDrop();
        }

        @Override
        public boolean importData(TransferSupport support) {
            return canImport(support) && drop(support.getTransferable());
        }
    }
}
