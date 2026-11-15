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
        header = new JPanel(new BorderLayout(6, 0)) {
            @Override public void doLayout() {
                refreshToolVisibility();
                super.doLayout();
            }
        };
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 8));
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setMinimumSize(new Dimension(0, 0));
        header.add(environment, BorderLayout.WEST);
        header.add(label, BorderLayout.CENTER);
        setInputState(false, "Disconnected", false);
        var right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        right.setOpaque(false);
        tools.setOpaque(false);
        tools.getAccessibleContext().setAccessibleName("Session toolbar");
        timeout.setIcon(WorkspaceIcon.ALARM);
        timeout.setVisible(false);
        right.add(timeout);
        right.add(tools);
        right.add(input);
        header.add(right, BorderLayout.EAST);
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
        refreshToolVisibility();
        header.revalidate();
        header.repaint();
    }

    private void refreshToolVisibility() {
        int reserved = 170 + environment.getPreferredSize().width + input.getPreferredSize().width
                + (timeout.isVisible() ? timeout.getPreferredSize().width + 6 : 0);
        boolean fits = showTools && header.getWidth() >= reserved + tools.getPreferredSize().width;
        if (tools.isVisible() != fits) tools.setVisible(fits);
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
        if (timeout.isVisible() != visible) {
            timeout.setVisible(visible);
            refreshToolbarLayout();
        }
    }
}
