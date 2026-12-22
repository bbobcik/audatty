# Capture Terminal

Capture Terminal shows you exactly what you are about to copy or save from a terminal.

## When to use it

Dragging over a long output is awkward, and you can easily copy more than you meant to.

Use a capture to:

- attach the output of a session to a ticket,
- save the history before you close a session,
- put output with its colors into a document.

![](img/screens/capture-terminal.png)

## Open it

Choose {menu:terminal.capture}, or choose **Use capture** in the terminal's right-click menu.

## Controls

| Control | What it does |
|---|---|
| **Capture** | Chooses the selection, the screen, or the history and screen |
| **Join soft wraps** | Joins lines that the window width split |
| **Keep trailing spaces** | Keeps spaces at the ends of lines |
| **Rich text (HTML)** | Keeps colors in the copy or the file |
| **Copy** | Puts the capture on the clipboard |
| **Export…** | Saves it to a new file |

## Defaults and limits

- The preview shows up to 65,536 characters, and **Export…** saves all of the chosen range.
- Audatty does not record sessions by itself.
- A capture can contain secrets that appeared on the screen, so check the preview before you share it.

## Related topics

- {topic:term.selection}
- {topic:term.history}
- {topic:trouble.evidence}
