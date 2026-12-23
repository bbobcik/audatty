package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.gui.SessionCaption;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.terminal.swing.TerminalInputMode;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.Icon;
import javax.swing.ButtonGroup;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Keeps the session identity and input status adjacent to its terminal. */
public final class SessionTerminalView extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int HEADER_GAP = 6;

    private SessionCaption caption = new SessionCaption("", "");
    private final javax.swing.JMenuItem inputIdentity = new javax.swing.JMenuItem();
    private final JLabel unavailable = new JLabel();
    private final JButton more = new JButton("…");
    private final JLabel label = new JLabel();
    private final JButton input = new JButton(WorkspaceIcon.KEYBOARD_OFF) {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(22, 22);
        }
    };
    private final JLabel environment = new JLabel();
    private final JLabel safetyNet = new JLabel();
    private final JLabel timeout = new JLabel();
    private final JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final JPanel header;
    private final JComponent terminal;
    private final TerminalLayers terminalLayers;
    private TerminalInputMode inputMode = TerminalInputMode.ENABLE_ALL;
    private transient Consumer<TerminalInputMode> onInputMode = ignored -> {};
    private boolean keyboardOwner;
    private boolean snippetLocked;
    private boolean connected;
    private String connectionState;
    private transient List<Tool> commands = List.of();
    private final List<AbstractButton> buttons = new ArrayList<>();
    /** Dividers keyed by the index of the command that opens their group. */
    private final Map<Integer, JComponent> dividers = new HashMap<>();
    private PresentationKeystrokeControls presentationControls;
    private boolean showTools = true;

    public record Tool(String name, String shortcut, Icon icon, BooleanSupplier enabled, Runnable invoke,
                       BooleanSupplier selected, Supplier<String> disabledHint, Supplier<String> currentName) {
        public Tool(String name, String shortcut, Icon icon, BooleanSupplier enabled, Runnable invoke) {
            this(name, shortcut, icon, enabled, invoke, null, null, null);
        }

        public Tool(String name, String shortcut, Icon icon, BooleanSupplier enabled, Runnable invoke,
                    BooleanSupplier selected) {
            this(name, shortcut, icon, enabled, invoke, selected, null, null);
        }

        public Tool(String name, String shortcut, Icon icon, BooleanSupplier enabled, Runnable invoke,
                    BooleanSupplier selected, Supplier<String> disabledHint) {
            this(name, shortcut, icon, enabled, invoke, selected, disabledHint, null);
        }

        String displayName() {
            return currentName == null ? name : currentName.get();
        }

        String hint() {
            String label = displayName();
            return shortcut.isEmpty() ? label : label + " (" + shortcut + ")";
        }
    }

    public SessionTerminalView(String name, JComponent terminal) {
        super(new BorderLayout());
        this.terminal = terminal;
        header = new JPanel(null) {
            @Override public void doLayout() {
                layoutHeader();
            }

            @Override public Dimension getPreferredSize() {
                var insets = getInsets();
                int height = Math.max(label.getPreferredSize().height, input.getPreferredSize().height);
                if (environment.isVisible()) height = Math.max(height, environment.getPreferredSize().height);
                if (timeout.isVisible()) height = Math.max(height, timeout.getPreferredSize().height);
                if (showTools) height = Math.max(height, toolsHeight());
                return new Dimension(insets.left + insets.right + identityInset()
                        + titleReservation() + rightWidth(showTools ? commands.size() : -1) + HEADER_GAP,
                        insets.top + insets.bottom + height);
            }
        };
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 8));
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setMinimumSize(new Dimension(0, 0));
        header.add(environment);
        safetyNet.putClientProperty("html.disable", true);
        safetyNet.setFont(safetyNet.getFont().deriveFont(java.awt.Font.BOLD));
        safetyNet.setVisible(false);
        header.add(safetyNet);
        header.add(label);
        header.add(unavailable);
        unavailable.setVisible(false);
        more.setMargin(new java.awt.Insets(0, 4, 0, 4));
        more.getAccessibleContext().setAccessibleName("More session actions");
        more.setToolTipText("More session actions");
        more.addActionListener(event -> showOverflow());
        header.add(more);
        configureInputMenu();
        setInputState(false, "Disconnected", false);
        tools.setOpaque(false);
        tools.getAccessibleContext().setAccessibleName("Session toolbar");
        timeout.setIcon(WorkspaceIcon.ALARM);
        timeout.setVisible(false);
        header.add(timeout);
        header.add(tools);
        header.add(input);
        add(header, BorderLayout.NORTH);
        terminalLayers = new TerminalLayers(terminal);
        add(terminalLayers, BorderLayout.CENTER);
        setSessionLabel(name);
    }

    public void setTools(List<Tool> commands) {
        setToolGroups(List.of(commands));
    }

    /** Shows the commands in order, with a divider between consecutive groups. */
    public void setToolGroups(List<List<Tool>> groups) {
        this.commands = groups.stream().flatMap(List::stream).toList();
        tools.removeAll();
        buttons.clear();
        dividers.clear();
        int groupStart = 0;
        for (var group : groups) {
            if (groupStart > 0 && !group.isEmpty()) dividers.put(groupStart, new ToolDivider());
            groupStart += group.size();
        }
        for (var command : this.commands) {
            var divider = dividers.get(buttons.size());
            if (divider != null) tools.add(divider);
            AbstractButton button = command.selected() == null ? new JButton(command.icon())
                    : new javax.swing.JToggleButton(command.icon());
            configureToolbarButton(button, command.name(), command.hint());
            button.addActionListener(event -> {
                if (command.enabled().getAsBoolean()) {
                    if (command.currentName() == null) terminal.requestFocusInWindow();
                    command.invoke().run();
                }
            });
            tools.add(button);
            buttons.add(button);
        }
        if (presentationControls != null) tools.add(presentationControls);
        refreshTools();
        refreshToolbarLayout();
    }

    public void refreshTools() {
        for (int index = 0; index < commands.size(); index++) {
            Tool command = commands.get(index);
            AbstractButton button = buttons.get(index);
            button.setEnabled(command.enabled().getAsBoolean());
            if (command.selected() != null) button.setSelected(command.selected().getAsBoolean());
            if (command.currentName() != null) button.getAccessibleContext().setAccessibleName(command.displayName());
            if (command.disabledHint() != null || command.currentName() != null) {
                String reason = button.isEnabled() || command.disabledHint() == null ? "" : command.disabledHint().get();
                button.setToolTipText(reason.isBlank() ? command.hint() : reason);
            }
        }
    }

    public void mountSftpOverlay(JComponent content) {
        terminalLayers.mount(content);
    }

    public void unmountSftpOverlay(JComponent content) {
        terminalLayers.unmount(content);
    }

    public boolean sftpOverlayMounted() { return terminalLayers.overlayHolder.getParent() == terminalLayers; }

    private static final class ToolDivider extends JComponent {
        private static final long serialVersionUID = 1L;

        @Override public Dimension getPreferredSize() { return new Dimension(11, 18); }

        @Override protected void paintComponent(java.awt.Graphics graphics) {
            graphics.setColor(GuiDefaults.TOOL_EDGE);
            graphics.drawLine(getWidth() / 2, 1, getWidth() / 2, getHeight() - 2);
        }
    }

    private static final class TerminalLayers extends javax.swing.JLayeredPane {
        private final JComponent terminal;
        private boolean restoreFocusable;
        private final JPanel terminalHolder = new JPanel(new BorderLayout());
        private final JPanel overlayHolder = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(java.awt.Graphics graphics) {
                var base = javax.swing.UIManager.getColor("Panel.background");
                if (base == null) base = getBackground();
                graphics.setColor(new java.awt.Color(base.getRed(), base.getGreen(), base.getBlue(), 222));
                graphics.fillRect(0, 0, getWidth(), getHeight());
            }
        };

        TerminalLayers(JComponent terminal) {
            this.terminal = terminal;
            terminalHolder.add(terminal, BorderLayout.CENTER);
            add(terminalHolder, DEFAULT_LAYER);
            overlayHolder.setOpaque(false);
        }

        void mount(JComponent content) {
            restoreFocusable = terminal.isFocusable();
            terminal.setFocusable(false);
            overlayHolder.add(content, BorderLayout.CENTER);
            add(overlayHolder, PALETTE_LAYER);
            doLayout();
            revalidate();
            repaint();
        }

        void unmount(JComponent content) {
            overlayHolder.remove(content);
            remove(overlayHolder);
            terminal.setFocusable(restoreFocusable);
            revalidate();
            repaint();
        }

        @Override public boolean isOptimizedDrawingEnabled() { return false; }

        @Override public void doLayout() {
            for (var layer : getComponents()) layer.setBounds(0, 0, getWidth(), getHeight());
        }

        @Override public Dimension getPreferredSize() { return terminalHolder.getPreferredSize(); }
        @Override public Dimension getMinimumSize() { return terminalHolder.getMinimumSize(); }
    }

    public void setToolsVisible(boolean visible) {
        showTools = visible;
        refreshToolbarLayout();
    }

    public void setPresentationControls(PresentationKeystrokeControls controls) {
        if (presentationControls != null) {
            tools.remove(presentationControls);
            presentationControls.setFocusAfterActivation(() -> {});
        }
        presentationControls = controls;
        if (controls != null) {
            controls.setFocusAfterActivation(terminal::requestFocusInWindow);
            tools.add(controls);
        }
        refreshToolbarLayout();
    }

    static void configureToolbarButton(AbstractButton button, String name, String tooltip) {
        WorkspaceToolStrip.iconButton(button, name, tooltip);
        button.setRequestFocusEnabled(false);
    }

    private void refreshToolbarLayout() {
        layoutHeader();
        header.revalidate();
        header.repaint();
    }

    private void showOverflow() {
        var menu = new JPopupMenu();
        var identity = new javax.swing.JMenuItem();
        identity.putClientProperty("html.disable", true);
        identity.setText(caption.full());
        identity.setEnabled(false);
        menu.add(identity);
        menu.addSeparator();
        boolean listed = false;
        for (int i = 0; i < commands.size(); i++) {
            var command = commands.get(i);
            var button = buttons.get(i);
            if (tools.isVisible() && button.isVisible()) continue;
            if (listed && dividers.containsKey(i)) menu.addSeparator();
            listed = true;
            javax.swing.JMenuItem item = command.selected() == null
                    ? new javax.swing.JMenuItem(command.hint(), command.icon())
                    : new javax.swing.JCheckBoxMenuItem(command.hint(), command.selected().getAsBoolean());
            item.setEnabled(command.enabled().getAsBoolean());
            item.addActionListener(event -> button.doClick(0));
            menu.add(item);
        }
        menu.show(more, more.getWidth() - menu.getPreferredSize().width, more.getHeight());
    }

    private int titleReservation() {
        var metrics = label.getFontMetrics(label.getFont());
        return Math.min(metrics.stringWidth(caption.full()), 42 * metrics.charWidth('m'));
    }

    private int identityInset() {
        int inset = environment.isVisible() ? environment.getPreferredSize().width + HEADER_GAP : 0;
        return inset + (safetyNet.isVisible() ? safetyNet.getPreferredSize().width + HEADER_GAP : 0);
    }

    private int toolsHeight() {
        int height = 0;
        for (var tool : tools.getComponents()) height = Math.max(height, tool.getPreferredSize().height);
        return height;
    }

    /** Measures the toolbar with its first {@code count} commands, whether or not they are showing now. */
    private int toolsWidth(int count) {
        int width = presentationControls == null ? 0 : presentationControls.getPreferredSize().width;
        for (int index = 0; index < count; index++) {
            var divider = dividers.get(index);
            if (divider != null) width += divider.getPreferredSize().width;
            width += buttons.get(index).getPreferredSize().width;
        }
        return width;
    }

    /** Returns the space right of the title. A negative count leaves the toolbar out. */
    private int rightWidth(int commandCount) {
        return input.getPreferredSize().width
                + (unavailable.isVisible() ? unavailable.getPreferredSize().width + HEADER_GAP : 0)
                + (timeout.isVisible() ? timeout.getPreferredSize().width + HEADER_GAP : 0)
                + (commandCount >= 0 && toolsWidth(commandCount) > 0 ? toolsWidth(commandCount) + HEADER_GAP : 0);
    }

    private void layoutHeader() {
        var insets = header.getInsets();
        int width = Math.max(0, header.getWidth() - insets.left - insets.right);
        int height = Math.max(0, header.getHeight() - insets.top - insets.bottom);
        int room = width - identityInset() - titleReservation() - HEADER_GAP;
        // Commands move to the overflow menu from the end, so the first ones stay visible longest.
        int shown = showTools ? commands.size() : -1;
        while (shown >= 0 && room < rightWidth(shown)
                + (shown < commands.size() ? more.getPreferredSize().width + HEADER_GAP : 0)) shown--;
        for (int index = 0; index < commands.size(); index++) buttons.get(index).setVisible(index < shown);
        for (var divider : dividers.entrySet()) divider.getValue().setVisible(divider.getKey() < shown);
        tools.setVisible(shown >= 0 && toolsWidth(shown) > 0);
        more.setVisible(showTools && shown < commands.size());

        int right = insets.left + width;
        right = placeTrailing(input, right, insets.left, insets.top, height);
        if (more.isVisible()) right = placeTrailing(more, right, insets.left, insets.top, height);
        if (unavailable.isVisible()) right = placeTrailing(unavailable, right, insets.left, insets.top, height);
        if (tools.isVisible()) right = placeTrailing(tools, right, insets.left, insets.top, height);
        if (timeout.isVisible()) right = placeTrailing(timeout, right, insets.left, insets.top, height);
        int titleStart = Math.min(right, insets.left + identityInset());
        int badges = Math.max(0, titleStart - insets.left - HEADER_GAP);
        if (safetyNet.isVisible()) {
            int badge = Math.min(safetyNet.getPreferredSize().width, badges);
            safetyNet.setBounds(insets.left + badges - badge, insets.top, badge, height);
            badges = Math.max(0, badges - badge - HEADER_GAP);
        }
        if (environment.isVisible()) {
            environment.setBounds(insets.left, insets.top, badges, height);
        }
        if (width > 0) label.setText(caption.fit(label.getFontMetrics(label.getFont()), right - titleStart));
        label.setBounds(titleStart, insets.top, right - titleStart, height);
    }

    private static int placeTrailing(JComponent child, int right, int left, int y, int height) {
        var preferred = child.getPreferredSize();
        int width = Math.min(preferred.width, right - left);
        int childHeight = Math.min(preferred.height, height);
        child.setBounds(right - width, y + (height - childHeight) / 2, width, childHeight);
        return Math.max(left, right - width - HEADER_GAP);
    }

    /**
     * Shows the countdown of a lockout safety net beside the environment, or hides it when the text is empty.
     *
     * @return true when the badge appeared or disappeared
     */
    public boolean setSafetyNet(String text) {
        boolean shown = !text.isEmpty();
        boolean switched = shown != safetyNet.isVisible();
        if (!switched && text.equals(safetyNet.getText())) return false;
        safetyNet.setText(text);
        safetyNet.setVisible(shown);
        refreshToolbarLayout();
        return switched;
    }

    public void setAppearance(SessionAppearance appearance) {
        appearance.applyToBadge(environment);
        setBorder(appearance.perimeter());
        refreshToolbarLayout();
    }

    public void setSessionLabel(String name) {
        setSessionIdentity(name, "");
    }

    public void setSessionIdentity(String profile, String endpoint) {
        caption = new SessionCaption(profile, endpoint);
        String name = caption.full();
        label.setText(name);
        input.getAccessibleContext().setAccessibleDescription(name);
        header.revalidate();
        label.setToolTipText(name);
        inputIdentity.setText(name);
        label.getAccessibleContext().setAccessibleName(name);
    }

    public void setInputState(boolean keyboardOwner, String state, boolean connected) {
        this.keyboardOwner = keyboardOwner;
        this.connected = connected;
        this.connectionState = state;
        boolean failed = state.equals("FAILED") || state.equals("CLOSE FAILED");
        unavailable.setVisible(failed || state.equals("DISCONNECTED"));
        unavailable.setText(failed ? "Failed" : "Disconnected");
        unavailable.setForeground((failed ? GuiPalette.FAILURE : GuiPalette.SECONDARY).on(header));
        header.revalidate();
        refreshInputCue();
    }

    public void setSnippetLocked(boolean locked) { snippetLocked = locked; input.setEnabled(!locked); refreshInputCue(); }

    public void onInputModeChanged(Consumer<TerminalInputMode> callback) {
        onInputMode = callback;
    }

    private void configureInputMenu() {
        configureToolbarButton(input, "Session input mode", "Session input mode");
        input.setMargin(new java.awt.Insets(0, 0, 0, 0));
        var menu = new JPopupMenu();
        inputIdentity.putClientProperty("html.disable", true);
        inputIdentity.setEnabled(false);
        menu.add(inputIdentity);
        menu.addSeparator();
        var group = new ButtonGroup();
        for (var mode : TerminalInputMode.values()) {
            var item = new JRadioButtonMenuItem(inputAction(mode), mode == inputMode);
            item.addActionListener(event -> {
                inputMode = mode;
                onInputMode.accept(mode);
                refreshInputCue();
                terminal.requestFocusInWindow();
            });
            group.add(item);
            menu.add(item);
        }
        input.setComponentPopupMenu(menu);
        input.addActionListener(event -> menu.show(input, input.getWidth() - menu.getPreferredSize().width, input.getHeight()));
    }

    private void refreshInputCue() {
        if (snippetLocked) {
            String description = "Input blocked by the snippet wizard";
            input.setIcon(WorkspaceIcon.SNIPPET_LOCK); input.setToolTipText(description);
            input.getAccessibleContext().setAccessibleName(description); input.getAccessibleContext().setAccessibleDescription(caption.full() + " · " + description);
            return;
        }
        input.getAccessibleContext().setAccessibleName("Session input mode");
        String focus = connected ? keyboardOwner ? "Keyboard input" : "Keyboard input elsewhere" : connectionState;
        String description = inputAction(inputMode) + " · " + focus;
        var icon = switch (inputMode) {
            case ENABLE_ALL -> connected ? keyboardOwner ? WorkspaceIcon.KEYBOARD_ACTIVE : WorkspaceIcon.KEYBOARD_IDLE
                    : WorkspaceIcon.KEYBOARD_OFF;
            case DISABLE_KEYBOARD -> WorkspaceIcon.INPUT_KEYBOARD_DISABLED;
            case DISABLE_MOUSE -> WorkspaceIcon.INPUT_MOUSE_DISABLED;
            case DISABLE_ALL -> WorkspaceIcon.INPUT_ALL_DISABLED;
        };
        input.setIcon(icon);
        input.setToolTipText(description);
        input.getAccessibleContext().setAccessibleDescription(caption.full() + " · " + description);
    }

    private static String inputAction(TerminalInputMode mode) {
        return switch (mode) {
            case ENABLE_ALL -> "Enable all input";
            case DISABLE_KEYBOARD -> "Disable keyboard";
            case DISABLE_MOUSE -> "Disable mouse input";
            case DISABLE_ALL -> "Disable all input";
        };
    }

    public void setShellTimeout(String countdown, String description, WorkspaceIcon icon) {
        boolean visible = countdown != null;
        timeout.setText(countdown);
        timeout.setIcon(icon);
        timeout.setToolTipText(description);
        timeout.getAccessibleContext().setAccessibleName(description);
        timeout.setVisible(visible);
        refreshToolbarLayout();
    }
}
