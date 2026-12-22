# Command Editor

The Command Editor lets you write a command or script at leisure and send it to one session.

## When to use it

At the shell prompt, the first Enter runs the command, and a long command is awkward to correct.

Write in the editor when you:

- prepare a script of several lines and want to check it first,
- clean up a command that you copied from a document,
- send the same text to several sessions, one at a time.

![](img/screens/command-editor.png)

## Open it

Choose {menu:session.editor}, or press {key:session.editor}.

## Controls

| Control | What it does |
|---|---|
| **Target** | Names the session that receives the text |
| **Use Selected Session** | Changes the target to the session that is showing |
| **Tools** | Converts line endings, cleans whitespace, encodes and decodes, opens and saves local files |
| **Send** | Inserts the text at the prompt |
| **Send + Enter** | Inserts the text and presses Enter |
| **Clear** | Empties the draft |

## Defaults and limits

- The editor stays open while you work in other windows.
- Sending from the editor does not ask about line breaks again.
  Other paste warnings still appear.
- Text is sent as UTF-8, and the encodings in **Tools** apply to Base64 and local files.
- After a reconnect, select **Use Selected Session** before you send.
- If a file or decoded text cannot be read, choose the encoding that it was written in.
  A file with a byte order mark opens only in the encoding that the mark names.

## Related topics

- {topic:input.sequences}
- {topic:term.paste}
