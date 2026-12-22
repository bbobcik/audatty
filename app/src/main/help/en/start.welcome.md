# Audatty at a glance

Audatty is an SSH terminal client that keeps your saved servers, open sessions and file transfers in one window.

## Why it matters

Work on many servers soon means many terminal windows, addresses to remember and settings to repeat.
Audatty keeps them in one place and shows which window belongs to which server.

It helps when you:

- visit the same servers again and again,
- work on several servers at once and must not confuse them,
- need a terminal, file transfer and tunnels for the same server.

![](img/main-window-parts.svg)

## The parts of the window

1. The **menu bar** holds every command.
2. The **workspace strip** on the left shows or hides panels and opens the Session Overview.
3. **Connections** is the tree of your groups, saved servers and open sessions.
4. The **session header** names the destination of the terminal and holds the session buttons.
5. The **terminal** shows the remote shell.
6. The **status bar** shows the state of the selected item.

## Words used in this help

| Word | Meaning |
|---|---|
| **Profile** | A saved server: its address, account and settings |
| **Group** | A folder of profiles whose settings the profiles inherit |
| **Session** | One open connection with its terminal |
| **Tag** | A label that you give to profiles and groups |

## Find help

Press {key:help.contents} in most windows, or select **Help** in a dialog, to open the topic for what you are doing.
When the terminal has the keyboard, `F1` goes to the server, so use {key:help.contents} there.
You can also tap **Shift** twice and type `?` and a word, see {topic:session.omni}.

## Related topics

- {topic:start.first-connection}
- {topic:conn.tree}
- {topic:session.lifecycle}
- {topic:start.shortcuts}
