# Omni-command

Omni-command switches sessions, sends saved sensitive text and searches this help from the keyboard.

## When to use it

Reaching for the mouse and the menus interrupts your typing.

Use Omni-command to:

- jump to another session by its name,
- send a saved secret to a password question,
- look up help while you work.

![](img/screens/omni-command.png)

## Open it

Tap **Shift** twice in the main window or in a session window.

## Controls

| You type | The list shows |
|---|---|
| `.` | Open sessions to switch to |
| `+` | Saved sensitive entries for the connected session named in the window |
| `?` | Help topics, the best match first |

Use the arrow keys to choose, and Enter to run the choice.
For a sensitive entry, Enter sends the value, and Shift+Enter also sends Enter to the terminal.
For a help topic, Enter opens it in the help window.

## Defaults and limits

- The time allowed between the two taps is **Double-tap interval (ms)** on the **System** page, 250 ms by default.
- After you switch or reconnect a session, select **Use Selected Session** to change the target.

## Related topics

- {topic:trust.sensitive-text}
- {topic:session.windows}
