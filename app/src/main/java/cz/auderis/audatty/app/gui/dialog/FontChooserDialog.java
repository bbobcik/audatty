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
import java.util.stream.Stream;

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

    public static FontChoice chooseFixedWidth(Component owner, FontChoice initial, int minimum, int maximum) {
        return chooseSwing(owner, initial, Font.PLAIN, minimum, maximum, null, true);
    }

    static FontChoice chooseSwing(Component owner, FontChoice initial, int defaultStyle,
                                  int minimum, int maximum, String guidance) {
        return chooseSwing(owner, initial, defaultStyle, minimum, maximum, guidance, false);
    }

    private static FontChoice chooseSwing(Component owner, FontChoice initial, int defaultStyle,
                                          int minimum, int maximum, String guidance, boolean fixedWidthOnly) {
        var bundle = FixedWidthFonts.bundledFaces();
        var installed = Arrays.stream(GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts())
                .filter(font -> !FixedWidthFonts.isBundledFamily(font.getFamily(Locale.ROOT)));
        var families = Stream.concat(bundle.stream(), installed)
                .filter(font -> !fixedWidthOnly || FixedWidthFonts.isFixedWidth(font))
                .collect(Collectors.groupingBy(font -> font.getFamily(Locale.ROOT),
                        () -> new TreeMap<>(String.CASE_INSENSITIVE_ORDER),
                        Collectors.mapping(font -> font.getFontName(Locale.ROOT), Collectors.toList())));
        var family = new JComboBox<>(families.keySet().toArray(String[]::new));
        boolean familyInstalled = families.containsKey(initial.family());
        String initialFamily = familyInstalled ? families.ceilingKey(initial.family())
                : fixedWidthOnly ? FixedWidthFonts.defaultFont(12).getFamily(Locale.ROOT) : initial.family();
        if (!familyInstalled && !fixedWidthOnly) family.addItem(initialFamily);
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
        String initialFace = familyInstalled && initial.face() == null
                ? initial.font(defaultStyle).getFontName(Locale.ROOT) : initial.face();
        String preferredFace = fixedWidthOnly && initialFace != null
                ? families.getOrDefault(initialFamily, List.of()).stream().filter(initialFace::equalsIgnoreCase)
                        .findFirst().orElse(null)
                : initialFace;
        family.addActionListener(event -> {
            String selectedFamily = (String) family.getSelectedItem();
            String preferred = selectedFamily.equals(initialFamily) ? preferredFace : null;
            selectFaces(face, selectedFamily, families.get(selectedFamily), preferred);
            update.run();
        });
        selectFaces(face, initialFamily, families.get(initialFamily), preferredFace);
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
        String regular = new FontChoice(family, null, 12).font().getFontName(Locale.ROOT);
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
