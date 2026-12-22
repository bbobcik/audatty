# Terminal compatibility

Audatty emulates an xterm-style terminal.

| Feature | Support |
|---|---|
| Colors | 16, 256 and 24-bit |
| Text styles | Bold, faint, italic, underline styles, blink, inverse, strikethrough, overline |
| Screens | Main and alternate screen, scrollback |
| Line drawing | DEC special graphics |
| Mouse | Reporting to full-screen programs, including SGR coordinates |
| Paste | Bracketed paste |
| Keys | Function and editing keys with modifiers, application keypad |
| Window title | Shown beside the session name |
| Bell | A short flash |
| Clipboard requests from the server | Only after you approve each one |
| Web links | Open with Ctrl-click, after confirmation |
| Command marks | OSC 133, see {topic:term.history} |

Text is read and sent as UTF-8.
Graphics protocols that draw images are not supported.
There is no built-in tmux integration, and tmux runs as an ordinary program.
