package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.Icon;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Keeps the session identity and input status adjacent to its terminal. */
public final class SessionTerminalView extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int HEADER_GAP = 6;

    private final JLabel label = new JLabel();
    private final JLabel input = new JLabel(WorkspaceIcon.KEYBOARD_OFF, JLabel.CENTER) {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(22, 16);
        }
    };
    private final JLabel environment = new JLabel();
    private final JLabel timeout = new JLabel();
    private final JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final JPanel header;
    private transient List<Tool> commands = List.of();
    private PresentationKeystrokeControls presentationControls;
    private boolean showTools = true;

    public record Tool(String name, String shortcut, Icon icon, BooleanSupplier enabled, Runnable invoke) {}

    public SessionTerminalView(String name, JComponent terminal) {
        super(new BorderLayout());
        header = new JPanel(null) {
            @Override public void doLayout() {
                layoutHeader();
            }

            @Override public Dimension getPreferredSize() {
                var insets = getInsets();
                int height = Math.max(environment.getPreferredSize().height, label.getPreferredSize().height);
                height = Math.max(height, input.getPreferredSize().height);
                if (timeout.isVisible()) height = Math.max(height, timeout.getPreferredSize().height);
                if (showTools) height = Math.max(height, tools.getPreferredSize().height);
                return new Dimension(insets.left + insets.right + environment.getPreferredSize().width
                        + titleReservation() + rightWidth(showTools) + HEADER_GAP * 2,
                        insets.top + insets.bottom + height);
            }
        };
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 8));
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setMinimumSize(new Dimension(0, 0));
        header.add(environment);
        header.add(label);
        setInputState(false, "Disconnected", false);
        tools.setOpaque(false);
        tools.getAccessibleContext().setAccessibleName("Session toolbar");
        timeout.setIcon(WorkspaceIcon.ALARM);
        timeout.setVisible(false);
        header.add(timeout);
        header.add(tools);
        header.add(input);
        add(header, BorderLayout.NORTH);
        add(terminal, BorderLayout.CENTER);
        setSessionLabel(name);
    }

    public void setTools(List<Tool> commands) {
        this.commands = List.copyOf(commands);
        tools.removeAll();
        for (var command : commands) {
            var button = new JButton(command.icon());
            String hint = command.shortcut().isEmpty() ? command.name() : command.name() + " (" + command.shortcut() + ")";
            WorkspaceToolStrip.iconButton(button, command.name(), hint);
            button.addActionListener(event -> {
                if (command.enabled().getAsBoolean()) command.invoke().run();
            });
            tools.add(button);
        }
        if (presentationControls != null) tools.add(presentationControls);
        refreshTools();
        refreshToolbarLayout();
    }

    public void refreshTools() {
        for (int index = 0; index < commands.size(); index++) {
            tools.getComponent(index).setEnabled(commands.get(index).enabled().getAsBoolean());
        }
    }

    public void setToolsVisible(boolean visible) {
        showTools = visible;
        refreshToolbarLayout();
    }

    public void setPresentationControls(PresentationKeystrokeControls controls) {
        if (presentationControls != null) tools.remove(presentationControls);
        presentationControls = controls;
        if (controls != null) tools.add(controls);
        refreshToolbarLayout();
    }

    private void refreshToolbarLayout() {
        layoutHeader();
        header.revalidate();
        header.repaint();
    }

    private int titleReservation() {
        return Math.min(label.getPreferredSize().width, 12 * label.getFontMetrics(label.getFont()).charWidth('m'));
    }

    private int rightWidth(boolean withTools) {
        return input.getPreferredSize().width
                + (timeout.isVisible() ? timeout.getPreferredSize().width + HEADER_GAP : 0)
                + (withTools ? tools.getPreferredSize().width + HEADER_GAP : 0);
    }

    private void layoutHeader() {
        var insets = header.getInsets();
        int width = Math.max(0, header.getWidth() - insets.left - insets.right);
        int height = Math.max(0, header.getHeight() - insets.top - insets.bottom);
        boolean fits = showTools && width >= environment.getPreferredSize().width + titleReservation()
                + HEADER_GAP * 2 + rightWidth(true);
        tools.setVisible(fits);

        int right = insets.left + width;
        right = placeTrailing(input, right, insets.left, insets.top, height);
        if (tools.isVisible()) right = placeTrailing(tools, right, insets.left, insets.top, height);
        if (timeout.isVisible()) right = placeTrailing(timeout, right, insets.left, insets.top, height);
        int badgeWidth = Math.min(environment.getPreferredSize().width, right - insets.left);
        environment.setBounds(insets.left, insets.top, badgeWidth, height);
        int titleStart = Math.min(right, insets.left + badgeWidth + HEADER_GAP);
        label.setBounds(titleStart, insets.top, right - titleStart, height);
    }

    private static int placeTrailing(JComponent child, int right, int left, int y, int height) {
        var preferred = child.getPreferredSize();
        int width = Math.min(preferred.width, right - left);
        int childHeight = Math.min(preferred.height, height);
        child.setBounds(right - width, y + (height - childHeight) / 2, width, childHeight);
        return Math.max(left, right - width - HEADER_GAP);
    }

    public void setAppearance(SessionAppearance appearance) {
        appearance.applyToBadge(environment);
        setBorder(appearance.perimeter());
    }

    public void setSessionLabel(String name) {
        label.setText(name);
        label.setToolTipText(name);
        label.getAccessibleContext().setAccessibleName(name);
    }

    public void setInputState(boolean keyboardOwner, String state, boolean connected) {
        String text = connected ? keyboardOwner ? "Keyboard input" : "Keyboard input elsewhere" : state;
        if (!text.equals(input.getToolTipText())) {
            input.setIcon(connected ? keyboardOwner ? WorkspaceIcon.KEYBOARD_ACTIVE : WorkspaceIcon.KEYBOARD_IDLE
                    : WorkspaceIcon.KEYBOARD_OFF);
            input.setToolTipText(text);
            input.getAccessibleContext().setAccessibleName(text);
        }
    }

    public void setShellTimeout(String countdown, String description) {
        boolean visible = countdown != null;
        timeout.setText(countdown);
        timeout.setToolTipText(description);
        timeout.getAccessibleContext().setAccessibleName(description);
        timeout.setVisible(visible);
        refreshToolbarLayout();
    }
}
