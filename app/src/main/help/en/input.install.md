# Install snippets on a server

The wizard installs snippets for the account that is at the prompt, and shows every change before it makes it.

![](img/install-flow.svg)

## Before you start

You need a connected session with a shell prompt that is ready for input.
The server needs Linux tools, among them `base64`, `sha256sum` and `flock`.

## Steps

1. Choose {menu:shell.snippets} and select **Install…**.
   The session is locked against other input while the wizard is open.
2. Select **Detect** to find the shell and account, or choose the shell yourself.
3. Tick the files and installers, and edit the destinations if needed.
4. Select **Prepare selection** and read the exact contents.
5. Select **Inspect**.
   The server is examined and nothing is changed.
6. In **Foreground review**, check the account, host, folders and each effect.
7. Select **Apply reviewed plan**.

## Result

The wizard reports each effect.
Copies of changed files are kept in `~/.audatty-snippet-backups/`.
The changes take effect when the shell or program starts next.

A reviewed plan expires after ten minutes and works once.

To install by hand instead, select **Save script file…**, copy the file to the server and run `sh` on it in the right account.

## If it fails

- **Inspect or Apply is blocked.** A command is running, or a full-screen program is open.
  Return to the prompt.
- **Something changed since the review.** Select **Inspect** again.
- **The connection stopped during Apply.** Some files may already be changed.
  Inspect again before you continue.

## Related topics

- {topic:input.snippets}
- {topic:trust.key-enrollment}
