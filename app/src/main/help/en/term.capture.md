# Capture Terminal

Capture Terminal shows you exactly what you are about to copy or save from a terminal.

## When to use it

Dragging over a long output is awkward, and you can easily copy more than you meant to.

Use a capture to:

- attach the output of a session to a ticket,
- save the history before you close a session,
- hand over one command with its output,
- put output with bold and underlined text into a document.

![](img/screens/capture-terminal.png)

## Open it

Choose {menu:terminal.capture}, or choose **Use capture** in the terminal's right-click menu.
For single commands, open the window from Command History, as described below.

## Controls

The window has a range to choose, two text options, a format and three buttons, described below.

## Capture modes

The **Capture** list chooses how much of the terminal the window takes.

![](img/capture-modes.svg)

| Mode | What it takes | Use it for | Offered |
|---|---|---|---|
| **Current screen** | The lines that the terminal shows now | What you are looking at, such as a status page or an error | Always |
| **Scrollback and screen** | All lines that the history still holds, and the screen | A whole work session or a long build log | When lines have scrolled into the history |
| **Command**, **Output**, **Command and output** | One command that you ran | A precise excerpt for a ticket | From Command History |

To capture a part that you mark with the mouse, copy the selection instead, see {topic:term.selection}.

### Current screen

This is the choice when the window opens.
If you scrolled back before you opened the window, it takes the lines that you scrolled to.
In a full-screen program, such as an editor or a monitor, it takes what the program shows.

### Scrollback and screen

The history holds 10,000 lines unless you changed it on the **Terminal** page.
Older lines are gone and cannot be captured.
A full-screen program has no history of its own, so this mode is not offered while one runs.

![](img/screens/capture-history.png)

### Command ranges

With shell integration, Audatty knows where each command and its output begin and end.

1. Choose {menu:terminal.history}.
2. Select a command and select **Preview Capture**.
3. Choose **Command**, **Output** or **Command and output**.

If you select several commands first, the window offers them together as **Selected blocks**.

![](img/screens/capture-command.png)

Command History needs the shell to mark its commands, see {topic:term.history}.

## Formatting options

These options change the text, not the range.
The preview shows the result of the first two at once.

| Option | Off | On |
|---|---|---|
| **Join soft wraps** (on by default) | A long line stays cut where the window wrapped it | The line is one line again |
| **Keep trailing spaces** | Spaces at the ends of lines are removed | They are kept |
| **Rich text (HTML)** | Plain text | Bold, italic, underline and strikethrough are kept; colors are not |

Join soft wraps when you want to run a copied command or search a log line.
For example, a window that is 30 columns wide shows one long command on two lines:

```
sudo systemctl restart nginx.s
ervice
```

With the option on, the capture has it on one line again, so you can run it.
Turn the option off when the capture must look like the screen.

Keep trailing spaces when columns must keep their exact width, such as in a table that another program reads.

## Copy or save

| Button | What it does |
|---|---|
| **Copy** | Puts the text on the clipboard; with rich text on, a plain and a formatted copy |
| **Export…** | Saves to a new file, `terminal.txt` or `terminal.html` |
| **Cancel** | Closes without doing anything |

## Defaults and limits

- A capture is a picture of the moment when the window opened. Later output is not added.
- The preview shows up to 65,536 characters, and **Export…** saves all of the chosen range.
- **Copy** refuses a capture over about 16 million characters. Use **Export…** then.
- **Export…** does not replace an existing file.
- Audatty does not record sessions by itself.
- A capture can contain secrets that appeared on the screen, so check the preview before you share it.

## Related topics

- {topic:term.selection}
- {topic:term.history}
- {topic:trouble.evidence}
