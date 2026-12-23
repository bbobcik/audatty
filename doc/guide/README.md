# Audatty guides

[Audatty](../../README.md) connects your desktop to computers running an SSH server.
A **session** is one live connection.
A **profile** remembers how to reach a server, so you can open a fresh session later.

## Explore Audatty

Start with [on-call work](on-call.md), [software development](development.md), [a home server](home.md) or [a live demonstration](presenting.md).

## Choose a task

- **I have an address and a login.** [Start Audatty, check the server’s identity and save your first profile](start.md).
- **I look after several machines.** [Mark production, search terminal output and reopen a group of sessions](sessions.md).
- **I repeat commands across servers.** [Inherit group settings, share commands by tag and handle exceptions](reuse.md).
- **I need a password at a remote prompt.** [Send it once or keep it in the PIN-protected vault](reuse.md#keep-secrets-out-of-templates).
- **I use sudo regularly.** [Answer password prompts in a local dialog](shell.md#answer-sudo-prompts-on-your-desktop).
- **I want to find failed commands.** [Try shell integration and install it for future sessions](shell.md#find-a-failed-command-and-keep-its-output).
- **I’m changing remote login rules.** [Set up a timed recovery before editing SSH or firewall settings](safety-net.md).
- **I need a file from a server.** [Download a log and keep both copies if the name already exists](files.md).
- **I’m testing a web app on a remote machine.** [Reach it from a local browser through SSH](tunnel.md).
- **I use a local AI assistant.** [Let it check session status without giving it command access](ai.md).

## Local settings and server keys

By default, Audatty keeps its settings and saved profiles in `.audatty/settings.json` in your home folder.
It records trusted server keys in `.audatty/known_hosts`.
Treat this folder as private.
Even a list of server names can reveal details about your network.

## More help

Choose **Help → Audatty Help** or press **Ctrl+Shift+H**.
Press **Ctrl+K** in the help window to search all topics.
For example, search for **jump host**, **paste** or **keyboard shortcuts**.
In a focused terminal, **F1** goes to the remote program.

For build instructions, testing and a map of the code, see [Developing Audatty](../../DEVELOPMENT.md).
