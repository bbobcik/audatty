package cz.auderis.audatty.app.gui.dialog;

import com.sun.jna.Platform;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Chooses a font family, face and size in one dialog. */
@Slf4j
public final class FontChooserDialog {
    private static final String FALLBACK_GUIDANCE = "Choose an available font below.";

    private FontChooserDialog() {}

    public static FontChoice choose(Component owner, FontChoice initial, int defaultStyle, int minimum, int maximum) {
        Window window = SwingUtilities.getWindowAncestor(owner);
        if (Platform.isWindows() && window != null && window.isShowing()) {
            try {
                return WindowsFontDialog.choose(window, initial, defaultStyle, minimum, maximum);
            } catch (WindowsFontDialog.Unavailable exception) {
                String guidance = exception.getMessage() + ". " + FALLBACK_GUIDANCE;
                log.warn("Font chooser fallback. {}", guidance);
                return chooseSwing(owner, initial, defaultStyle, minimum, maximum, guidance);
            } catch (LinkageError | IllegalArgumentException exception) {
                String guidance = "The Windows font dialog is unavailable. " + FALLBACK_GUIDANCE;
                log.warn("Font chooser fallback ({}). {}", exception.getClass().getSimpleName(), guidance);
                return chooseSwing(owner, initial, defaultStyle, minimum, maximum, guidance);
            }
        }
        return chooseSwing(owner, initial, defaultStyle, minimum, maximum, null);
    }

    static FontChoice chooseSwing(Component owner, FontChoice initial, int defaultStyle,
                                  int minimum, int maximum, String guidance) {
        var families = Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts())
                .collect(Collectors.groupingBy(font -> font.getFamily(Locale.ROOT),
                        () -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER),
                        Collectors.mapping(font -> font.getFontName(Locale.ROOT), Collectors.toList())));
        var family = new JComboBox<>(families.keySet().toArray(String[]::new));
        boolean familyInstalled = families.containsKey(initial.family());
        String initialFamily = familyInstalled ? families.ceilingKey(initial.family()) : initial.family();
        if (!familyInstalled) family.addItem(initialFamily);
        family.setSelectedItem(initialFamily);
        var face = new JComboBox<String>();
        face.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (value instanceof String name && family.getSelectedItem() instanceof String selectedFamily) {
                    setText(FontChoice.variantLabel(selectedFamily, name));
                }
                return this;
            }
        });
        var size = new JSpinner(new SpinnerNumberModel(Math.clamp(initial.size(), minimum, maximum), minimum, maximum, 1));
        var sample = new JLabel("Aa Bb 0123456789  { }  $ _");
        Runnable update = () -> sample.setFont(new FontChoice((String) family.getSelectedItem(),
                (String) face.getSelectedItem(), (int) size.getValue()).font(defaultStyle));
        String initialFace = initial.face() == null && familyInstalled
                ? initial.font(defaultStyle).getFontName(Locale.ROOT) : initial.face();
        family.addActionListener(event -> {
            String selectedFamily = (String) family.getSelectedItem();
            String preferred = selectedFamily.equals(initialFamily) ? initialFace : null;
            selectFaces(face, selectedFamily, families.get(selectedFamily), preferred);
            update.run();
        });
        selectFaces(face, initialFamily, families.get(initialFamily), initialFace);
        face.addActionListener(event -> update.run());
        size.addChangeListener(event -> update.run());
        update.run();

        var body = new JPanel(new MigLayout("insets 0, fillx, wrap 2", "[left][grow,fill]", ""));
        if (guidance != null) body.add(new JLabel(guidance), "span 2, wrap");
        addRow(body, "Font family", family);
        addRow(body, "Font style", face);
        addRow(body, "Font size", size);
        body.add(sample, "span 2, wmin 320, hmin 90");
        Object[] buttons = {"Choose Font", "Cancel"};
        int result = ResizableOptionPane.showOptionDialog(owner, body, "Choose Font", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
        if (result != 0) return null;
        String selectedFamily = (String) family.getSelectedItem();
        String selectedFace = (String) face.getSelectedItem();
        if (!families.containsKey(selectedFamily) && initial.face() == null) selectedFace = null;
        return new FontChoice(selectedFamily, selectedFace, (int) size.getValue());
    }

    private static void selectFaces(JComboBox<String> faces, String family, List<String> available, String preferred) {
        if (available == null) {
            faces.setModel(new DefaultComboBoxModel<>(new String[]{Objects.requireNonNullElse(preferred, family)}));
            return;
        }
        String regular = new Font(family, Font.PLAIN, 12).getFontName(Locale.ROOT);
        if (preferred != null && !available.contains(preferred)) {
            available = new ArrayList<>(available);
            available.add(preferred);
        }
        String[] options = available.stream().distinct().sorted(Comparator
                .comparing((String name) -> !name.equalsIgnoreCase(regular))
                .thenComparing(String.CASE_INSENSITIVE_ORDER)).toArray(String[]::new);
        faces.setModel(new DefaultComboBoxModel<>(options));
        if (preferred != null) faces.setSelectedItem(preferred);
    }

    private static void addRow(JPanel panel, String label, Component component) {
        var fieldLabel = new JLabel(label);
        fieldLabel.setLabelFor(component);
        panel.add(fieldLabel);
        panel.add(component);
    }
}
