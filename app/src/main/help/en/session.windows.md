# Session Overview, separate windows, Compact Mode and full screen

Arrange your sessions across windows and screens, and give the terminal as much room as you need.

## When to use it

With several sessions, finding the right terminal and giving it enough room become the problem.

Use these views to:

- watch a log on a second screen while you work on the first,
- find a session by what its screen shows,
- gain space for the terminal on a small screen.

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

The buttons above each terminal are explained in {topic:session.toolbar}.

## Defaults and limits

- The previews do not send input or change the size of the remote terminal.
- Press {key:workspace.compact} again to leave Compact Mode.
  The panels that were visible before return.
- A narrow terminal header moves buttons into its **…** menu.
- Audatty remembers window positions for each monitor arrangement.
  If a window is off the screen, choose {menu:view.reset-positions}.

## Related topics

- {topic:session.workspaces}
- {topic:term.presentation}
- {topic:session.omni}
