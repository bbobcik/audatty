# Session Overview, separate windows, Compact Mode and full screen

Arrange your sessions across windows and screens, and give the terminal as much room as you need.

![](img/screens/session-overview.png)

## Open it

| To | Choose |
|---|---|
| See previews of all open sessions | {menu:session.overview} |
| Put a session in its own window | {menu:session.window} |
| Hide the panels around the terminal | {menu:workspace.compact} |
| Fill the screen with one terminal | {menu:view.full-screen} |

## Controls

In the Session Overview, use the arrow keys to choose a session and Enter to show it.
**List view** shows the sessions as a list, and Esc closes the window.

Closing a separate window returns its terminal to the main window, and the session stays connected.

In the **View** menu, **Connections**, **Status Bar** and **Session Toolbar** show or hide one part each.
{menu:view.fit-columns} narrows the Connections panel until the terminal has 80 columns, if the window is wide enough.

## Defaults and limits

- The previews do not send input or change the size of the remote terminal.
- Leaving Compact Mode restores the panels that were visible before.
- A narrow terminal header hides buttons behind an ellipsis.
- Audatty remembers window positions for each monitor arrangement.
  If a window is off the screen, choose {menu:view.reset-positions}.

## Related topics

- {topic:session.workspaces}
- {topic:term.presentation}
- {topic:session.omni}
