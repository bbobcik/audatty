# Audatty

![Audatty’s terminal cat connects to development, staging and production servers](doc/guide/night-shift.svg)

**Audatty is a desktop SSH client for working on remote computers.**
Keep terminals, files and tunnels in one window.
Share settings across groups of servers, reuse commands with the right values for each host and jump back to the output of a failed command.

[Get started](doc/guide/start.md) · [Browse the guides](doc/guide/README.md) · [Build Audatty](DEVELOPMENT.md)

## Audatty at work

- **[DevOps and on-call engineers](doc/guide/on-call.md)** — Check the right logs across staging and production, even when the paths differ.
- **[Developers](doc/guide/development.md)** — Turn a failed remote test into a bug report with the command and its output.
- **[Home servers and occasional use](doc/guide/home.md)** — Check your backup drive months later without digging through old notes.
- **[Trainers and presenters](doc/guide/presenting.md)** — Share one readable terminal and give people a worked example to take away.

## Familiar features

| Everyday task | Built into Audatty |
| --- | --- |
| [Connect over SSH](doc/guide/start.md) | Passwords, private keys, keyboard-interactive sign-in and host key verification. |
| [Organize servers](doc/guide/start.md#use-your-openssh-config) | Searchable profiles, groups, tags and named hosts from your OpenSSH config. |
| [Work in several terminals](doc/guide/sessions.md) | Separate windows, saved layouts, scrollback search, copy and paste, custom fonts and colors. |
| [Transfer files](doc/guide/files.md) | Two-pane SFTP with [visual file age markers](doc/guide/files.md#spot-the-freshest-log), bookmarks and conflict review on direct connections. |
| [Forward ports](doc/guide/tunnel.md) | Local and remote forwarding, plus a dynamic SOCKS proxy. |
| [Reach private servers](doc/guide/sessions.md#reach-a-private-server) | SSH routes through up to four jump servers, with a host key check at every hop. |

## Beyond the basics

### Answer sudo prompts on your desktop

Type `sudo` as usual on the remote machine.
With **sudo Askpass** enabled, Audatty opens a local dialog when sudo needs a password.
Check the SSH destination and the command reported by the server, then pick a vault entry or type the password in the dialog.
Your clipboard stays untouched.

![Illustrated demo of sudo whoami opening Audatty’s local dialog, selecting a vault entry and returning to the shell](doc/guide/sudo.gif)

[Enable sudo Askpass for one shell or install it for future sessions](doc/guide/shell.md#answer-sudo-prompts-on-your-desktop).

### Rich configuration

- **Colored borders and tints** — Give each customer or project a distinct terminal color, even when the shell prompts look identical.
- **Inherited settings** — Set a key file, paste policy or shell timeout on a group and override just the setting that differs on one server.
  [Effective settings](doc/guide/reuse.md#trace-a-setting-back-to-its-source) shows where each value came from.
- **Settings shared by tag** — Give every web server the same saved commands, snippet variables and notification rules across different customer groups.
- **Production safeguards** — [Mark a production server](doc/guide/sessions.md#mark-production) to add a badge, a red border and mandatory review of pastes that trigger warnings.
- **Per-display appearance** — On Windows, use a larger terminal font on your laptop and fit more lines on an external monitor.

### Give a familiar command the right values

Save **Recent errors** once for all your web servers.
Audatty fills in the right log path for the selected server, asks how many lines you want and shows you the command before you send it.
[Build a reusable command with groups and tags](doc/guide/reuse.md#save-the-command-once).

### Put the shell to work

Many servers ship with conservative shell settings that leave useful features of modern shells tucked away.
Audatty offers ready-made presets so you can make each remote account feel familiar without hand-editing startup files.

- **See where you are.** A color prompt makes the account, host and current folder easy to spot when switching servers.
- **Spend less time retyping.** The Readline preset gives Bash case-insensitive completion and, in Emacs editing mode, lets you search command history with the arrow keys.

**Your prompt doubles as a hidden channel.**
With shell integration enabled, you can keep your familiar Bash, Zsh or fish prompt.
Behind the scenes, the shell sends invisible markers through the same SSH session to tell Audatty where each command starts and ends, which directory you’re in and how the command finished.

In this example, `test -f .env` prints nothing when the file is missing.
Audatty still knows the check failed because the shell reported its exit status.
Choose **Next Failure** in Command History, then **Show in Terminal** to jump back to the exact line.

![Command History selects the silent failure of test -f .env and highlights the command in the terminal](doc/guide/shell-history.gif)

For commands that do print output, you can copy just that run’s result or [share a selected excerpt with an AI assistant](doc/guide/ai.md).

[Try shell integration in one session](doc/guide/shell.md#try-it-in-one-shell) or let Audatty install your chosen presets for future logins after you review the changes.

### Keep a way back in

An existing SSH session can keep working even if a change blocks new logins.
On supported Linux servers, the [Lockout Safety Net](doc/guide/safety-net.md) starts a countdown before you change SSH or firewall settings.
If you lose access and can’t confirm the change, the server attempts to restore the saved settings.

## Get started

[Open your first SSH session](doc/guide/start.md) with a server address and an account.
Running from source requires JDK 25.
Press **Ctrl+Shift+H** in Audatty for the full manual.
