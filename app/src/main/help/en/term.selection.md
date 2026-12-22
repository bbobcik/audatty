# Select and copy

Select text in the terminal and copy it to the clipboard.

## When to use it

You often need a piece of the output elsewhere, such as in a ticket, a message or another command.

For example, to:

- copy a path or an identifier without retyping it,
- copy one column of a table with a rectangle selection,
- copy from a program that uses the mouse itself.

## Before you start

Scroll to the text with the mouse wheel, or with Shift+PageUp and Shift+PageDown.

## Steps

1. Drag over the text.
   Double-click selects a word, and triple-click selects a line.
2. To select a rectangle, hold **Alt** while you drag.
3. Press {key:terminal.copy} or Ctrl+Insert, or choose {menu:terminal.copy}.

## Result

The text is on the clipboard.
`Ctrl+C` still goes to the program on the server.

To select with the keyboard, hold **Ctrl+Shift** and press the arrow keys.
To remove the selection, tap **Esc** twice.
The **Selection** submenu of the **Session** menu also has **Clear** and **Select previous**.

The right-click menu has **Copy Selection**, or **Copy Visible Text** when nothing is selected, and **Use capture**.

## If it fails

- **Dragging does nothing in a full-screen program.** The program uses the mouse.
  Hold **Shift** while you drag.
- **The previous selection cannot be restored.** New output removed it from the history.

## Related topics

- {topic:term.capture}
- {topic:term.paste}
- {topic:session.search}
