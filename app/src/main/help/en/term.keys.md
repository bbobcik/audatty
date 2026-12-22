# Special keys and Hold Shell

Most keys go to the program on the server, and a few combinations belong to Audatty.

## Why it matters

One key press can be meant for Audatty or for the program on the server.

Look here when:

- a full-screen program needs function keys or navigation keys,
- you want to prevent accidental typing into a session,
- a shortcut does something other than you expect.

## Keys that Audatty keeps

Combinations of **Ctrl+Shift** with a letter run Audatty commands and are not sent.
Copy and paste also work with **Ctrl+Insert** and **Shift+Insert**.
Tapping **Esc** twice or **Shift** twice does the actions described in {topic:session.omni}.

## Special keys

Choose {menu:terminal.special-keys}, or press {key:terminal.special-keys}, to decide where function keys and navigation keys go.
The status bar shows **Keys to shell** or **Keys to Audatty**.

## Turn input off

The input icon in the session header can disable the keyboard, the mouse or both for that session.
Copy, selection and scrolling still work.

## Keyboard layouts

Characters that need **AltGr** are typed as on your computer.
**Shift+PageUp** and **Shift+PageDown** scroll the history, except in full-screen programs, which receive them.

## Hold Shell

{menu:shell.hold} asks a Bash shell with the timeout snippet to wait, and it is explained in {topic:session.keepalive}.

## Related topics

- {topic:start.shortcuts}
- {topic:ref.terminal}
