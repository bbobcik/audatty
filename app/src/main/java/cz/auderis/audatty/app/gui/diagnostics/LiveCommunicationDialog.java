package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureListener;
import cz.auderis.audatty.app.diagnostics.RawCommunicationDumpFormatter;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacket;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.text.BadLocationException;
import javax.swing.text.Style;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

/**
 * Shows a modeless live hex dump of raw bytes exchanged by one terminal session.
 */
public final class LiveCommunicationDialog extends JDialog {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_COLUMNS = 92;
    private static final int DEFAULT_ROWS = 28;

    private final transient RawCommunicationCaptureBuffer captureBuffer;
    private final transient RawCommunicationDumpFormatter formatter;
    private final transient RawCommunicationCaptureListener captureListener;
    private final JTextPane outputPane;

    /**
     * Creates a live communication diagnostics window for one session.
     */
    public LiveCommunicationDialog(JFrame owner, String sessionTitle, RawCommunicationCaptureBuffer captureBuffer) {
        super(owner, "Live Communication - " + sessionTitle, false);
        this.captureBuffer = captureBuffer;
        this.formatter = new RawCommunicationDumpFormatter();
        this.captureListener = this::appendPacketLater;
        this.outputPane = new JTextPane();
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPanel());
        setMinimumSize(new Dimension(760, 420));
        pack();
        setLocationRelativeTo(owner);
        installListenerLifecycle();
        appendPackets(captureBuffer.snapshot());
    }

    private JPanel contentPanel() {
        final JPanel panel = new JPanel(new MigLayout("insets 8, fill", "[grow,fill]", "[grow,fill][]"));
        outputPane.setEditable(false);
        outputPane.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        registerStyles(outputPane.getStyledDocument());
        final JScrollPane scrollPane = new JScrollPane(outputPane);
        final Font outputFont = outputPane.getFont();
        final java.awt.FontMetrics fontMetrics = outputPane.getFontMetrics(outputFont);
        final int preferredWidth = fontMetrics.charWidth('W') * DEFAULT_COLUMNS;
        final int preferredHeight = fontMetrics.getHeight() * DEFAULT_ROWS;
        scrollPane.setPreferredSize(new Dimension(preferredWidth, preferredHeight));
        panel.add(scrollPane, "grow, wrap");

        final JPanel buttons = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", ""));
        final JButton clear = new JButton("Clear View");
        clear.addActionListener(event -> outputPane.setText(""));
        buttons.add(clear, "cell 1 0");
        panel.add(buttons, "growx");
        return panel;
    }

    private void installListenerLifecycle() {
        addWindowListener(new WindowAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowOpened(WindowEvent event) {
                captureBuffer.addListener(captureListener);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowClosed(WindowEvent event) {
                captureBuffer.removeListener(captureListener);
            }
        });
    }

    private void appendPacketLater(RawCommunicationPacket packet) {
        SwingUtilities.invokeLater(() -> appendPacket(packet));
    }

    private void appendPackets(List<RawCommunicationPacket> packets) {
        for (RawCommunicationPacket packet : packets) {
            appendPacket(packet);
        }
    }

    private void appendPacket(RawCommunicationPacket packet) {
        final StyledDocument document = outputPane.getStyledDocument();
        final String text = formatter.format(packet) + System.lineSeparator();
        try {
            final int documentEnd = document.getLength();
            final RawCommunicationPacketKind packetKind = packet.kind();
            final Style packetStyle = styleFor(document, packetKind);
            document.insertString(documentEnd, text, packetStyle);
            final int newDocumentEnd = document.getLength();
            outputPane.setCaretPosition(newDocumentEnd);
        } catch (BadLocationException exception) {
            throw new IllegalStateException("Unable to append raw communication packet", exception);
        }
    }

    private void registerStyles(StyledDocument document) {
        configureStyle(document, RawCommunicationPacketKind.INCOMING_DISPLAYED, Color.BLACK);
        configureStyle(document, RawCommunicationPacketKind.INCOMING_HIDDEN, Color.GRAY);
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_KEYBOARD, new Color(190, 35, 35));
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_MOUSE, new Color(170, 35, 170));
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_OTHER, Color.GRAY);
        configureStyle(document, RawCommunicationPacketKind.OUTGOING_SENSITIVE, Color.GRAY);
    }

    private void configureStyle(StyledDocument document, RawCommunicationPacketKind kind, Color color) {
        final Style style = document.addStyle(kind.name(), null);
        StyleConstants.setForeground(style, color);
    }

    private Style styleFor(StyledDocument document, RawCommunicationPacketKind kind) {
        return document.getStyle(kind.name());
    }
}
