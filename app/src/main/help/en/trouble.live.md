# Use Live Communication

Live Communication shows the raw data of a session while it flows, to explain strange terminal output.

![](img/screens/live-communication.png)

## Before you start

Show the session that has the problem.

## Steps

1. Choose {menu:diagnostics.live}.
2. Repeat what goes wrong in the terminal.
3. Scroll up to pause and read.
4. Select **Resume Live** to follow again, or **Clear View** to start over.
5. Close the window to stop capturing.

## Result

You see the bytes of the session, including control sequences.

The view can show everything that you type and receive, including secrets.
Audatty stops the capture when you send sensitive text.

## If it fails

- **The window stays empty.** Nothing has been sent or received since you opened it.

## Related topics

- {topic:ref.terminal}
- {topic:trouble.log}
