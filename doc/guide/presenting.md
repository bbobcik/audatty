[Audatty](../../README.md) / [Guides](README.md)

# Audatty for trainers and presenters

You’re showing a colleague how to check disk space on Linux.
They need to see the command, the columns in the result and the keys you press.
You still need your notes and other sessions nearby.

**Give the audience its own terminal window.**
Presentation Mode mirrors one session in larger type while you work in the main window.
It accepts no input and leaves the remote terminal’s dimensions alone.

![The presenter sees the list of sessions and the demo terminal. The audience sees only the demo terminal in larger type.](presentation.svg)

## Set up the audience view

1. Open a session on a demo machine with sample data.
2. Choose **View → Presentation Mode** and move the mirror to the projector, or share only that window in your meeting.
3. Under **View → Presentation Keystrokes**, choose **Show special keystrokes** to demonstrate keys such as Tab and the arrows.
4. Work in the main terminal and watch the mirror follow along.

The mirror shows terminal output, including any sensitive data printed there.
Avoid entering secrets during a demonstration and hide keystrokes before typing private text.

## Keep the example ready

Save `df -h /` as an [input sequence](home.md#save-a-command-in-your-own-words) called **Space on the root filesystem**.
Select **Send** to put the line at the prompt.
Explain the options while everyone can see the command, then press Enter.

## Leave a worked example

With [shell integration](shell.md#find-a-failed-command-and-keep-its-output), select the command in **Session → Command History…**.
Choose **Preview Capture → Command and output** and check the excerpt.

<img src="demo-capture.png" width="555" alt="Capture Terminal shows df -h / and its result, with options to copy or export just this example">

Keep **Join soft wraps** on so a long command copies as one line.
Choose **Rich text (HTML)** if you want to preserve emphasis in course notes.
You can also select text by hand without shell integration.

**Try it first** on one screen.
Open the mirror beside your terminal and toggle Presentation Mode again when you’re done.
