[Audatty](../../README.md) / [Guides](README.md)

# Audatty for developers

A test fails on the Linux build host but passes on your laptop.
By the time a teammate asks for the failure, you’ve already tried two fixes and run the test again.

**Go back to the failed run and copy its output without rerunning the test.**
With [shell integration](shell.md#find-a-failed-command-and-keep-its-output), Audatty can tell one invocation of `make test` from the next, even when the command text is identical.

## Keep the failure with the command

Open **Session → Command History…** and use **Next Failure**.
Choose **Show in Terminal** to read the surrounding output, or **Preview Capture** to lift out just that run.

![Command History highlights the failed make test run between git pull and uptime](test-history.png)

Choose **Command and output** for a bug report.
Check the preview for tokens and private data before copying it.
If you use an [AI assistant](ai.md), you can review a specific excerpt and its recipient before sharing.
Capture the run while it’s still in scrollback.

## Shorten the next test cycle

Open **Session → Command Editor** to edit a multiline test invocation away from the prompt.
You can keep the draft open while you inspect a different terminal.
Check **Target** before sending it.

For a test you run often, save an [input sequence](reuse.md#save-the-command-once) such as `pytest -k ${text:pattern}`.

![The Build host input sequence named Run selected tests has a placeholder for the pytest pattern](tests.png)

Enter `checkout and timeout` when prompted.
Audatty quotes that expression as one argument and lets you review `pytest -k 'checkout and timeout'`.

If a build runs quietly for minutes, select the bell and switch back to your editor.
**Notify Me** can alert you when output resumes after a quiet period.
Check the exit status to see whether the build passed.

## Open the remote app locally

A development server listening on the remote machine’s `127.0.0.1` is out of reach from your laptop’s browser.
[Forward a local port](tunnel.md) through the same SSH session and open the app on your laptop.

![A browser on laptop port 18080 connects through SSH to port 8080 on the development server](forwarding.svg)

In this example, enter `http://127.0.0.1:18080` in your browser.
The app keeps listening on port `8080` on the remote machine.
Save the forwarding rule with the project’s connection for the next run.

**Try it first** with [shell integration for one session](shell.md#try-it-in-one-shell).
You can test failure navigation before changing any startup files.
