# The session header and its toolbar

Each terminal has a header that tells you where you are and holds the commands for that session.

## Open it

Open a session.
The header is above the terminal, in the main window and in a separate window.

![](img/session-toolbar.svg)

The pictured session belongs to a profile that is marked as production.

## Controls

| No. | Part | What it does | Shortcut |
|---|---|---|---|
| 1 | Environment badge | Shows **Production**, **Test** or **Development**, see {topic:conn.environment} | |
| 2 | Session name and address | Names the session and the account, host and port | |
| 3 | **Open SFTP** | Opens or hides the file transfer over the terminal, see {topic:files.browse} | Ctrl+Shift+S |
| 4 | **Command Editor** | Writes a longer command before you send it, see {topic:input.editor} | Ctrl+Shift+E |
| 5 | **Input Sequences** | Sends a saved text or secret, see {topic:input.sequences} | Ctrl+Shift+U |
| 6 | **Session Inspector** | Shows what Audatty knows about the session, see {topic:session.inspector} | Ctrl+Shift+I |
| 7 | **Notify Me** | Asks for one alert when the session needs you, see {topic:session.notifications} | |
| 8 | **Hold Shell** | Asks a Bash shell with the timeout snippet to wait longer, see {topic:term.keys} | |
| 9 | **Reconnect** | Connects a disconnected or failed session again | Ctrl+Shift+R |
| 10 | **Disconnect** | Ends the remote shell and keeps the text | Ctrl+Shift+D |
| 11 | **Move Session Between Windows** | Puts the session in its own window, or brings it back | Ctrl+Shift+B |
| 12 | **Close Session** | Removes the session and its text | Ctrl+Shift+W |
| 13 | **Session input mode** | Shows where your typing goes and blocks input | |

The buttons form four groups: work in the session, watch it, control the connection, and place or end it.

## Reading the state

- A gray button cannot be used now.
  Point at it to see why, where Audatty knows the reason.
- A pressed button is on, such as **Notify Me** while it waits.
- **Disconnected** or **Failed** appears next to the toolbar when the connection is gone.
- A countdown with a clock icon appears left of the toolbar when the shell has a time limit.

The keyboard button (13) shows whether your typing reaches this terminal.
Select it to choose one of these modes:

| Mode | Keyboard | Mouse input to the program |
|---|---|---|
| **Enable all input** | Sent | Sent |
| **Disable keyboard** | Blocked | Sent |
| **Disable mouse input** | Sent | Blocked |
| **Disable all** | Blocked | Blocked |

Use **Disable all** to watch a running job without the risk of stopping it with a key.

## Defaults and limits

- In a narrow window the buttons move, from the right end, into a menu behind the **…** button.
- {menu:view.session-toolbar} shows or hides the buttons. The name and the input button stay.
- Most commands are also in the **Session** menu.

## Related topics

- {topic:session.lifecycle}
- {topic:session.windows}
- {topic:conn.environment}
