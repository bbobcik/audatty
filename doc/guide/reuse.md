[Audatty](../../README.md) / [Guides](README.md)

# Reuse one command across different servers

You want the last 50 lines of a web server’s error log.
Staging and production keep their logs in different folders, and one older host has its own layout.

Save **Recent errors** once.
Let Audatty look up the file for the selected connection and ask you how many lines to read.

![One saved command uses a staging path, a production path or the older server’s own path](log-paths.svg)

## Set defaults on groups

In **Connections**, organize your [saved profiles](start.md#save-the-connection) under **Staging** and **Production**.
Select each group, open **Snippet Variables** and define `error_log`.
On the older server’s profile, define the same variable with its own value.
Choose **Save All** after each edit.

| Set the value on | Example value | Profiles that use it |
| --- | --- | --- |
| Staging group | `/srv/test/error.log` | Web test |
| Production group | `/var/log/web/error.log` | Web 01 and other production hosts without an override |
| Web 02 profile | `/opt/legacy/error.log` | Web 02 only |

Use real paths that your account can read.
The closest definition wins, so a change to **Production** leaves **Web 02** alone.
On a profile, **Snippet Variables** shows the source of each value.

## Save the command once

A group is useful for settings that follow the tree.
A tag lets you share something across different branches of that tree.

1. Choose **Connections → Tags → Manage Connection Tags…** and create a **Web** tag.
2. On the tag’s **Input Sequences** tab, add a **Normal** entry called **Recent errors**.
   Use the following text, then save the entry.

   ```text
   tail -n ${integer:lines} -- @@{error_log}@@
   ```

3. Select the web profiles and choose **Connections → Tags → Edit Selected Tags…**.
   Tick **Web** and select **Save Tags**.
4. Open a session and choose **Session → Input Sequences**.
   Check **Target**, choose **Recent errors**, select **Send** and enter `50` when asked.

On **Web 01**, the review should show `tail -n 50 -- '/var/log/web/error.log'`.
On **Web 02**, the same entry gives you `tail -n 50 -- '/opt/legacy/error.log'`.
Each send targets one session.
Cancel at review to compare without running anything.

The `${integer:lines}` part asks for a whole number each time.
The `@@{error_log}@@` part takes its value from the saved connection and Audatty quotes it for the shell.
If the variable is missing, Audatty stops before sending.
Check the target carefully if you’ve used `ssh` inside the shell or moved into a container.

## Trace a setting back to its source

Open **Effective settings** on the profile to see where a sign-in or terminal setting came from.

- **Groups** can share an authentication method, key file, terminal appearance and paste policy.
  Choose **Use inherited** where offered to follow the parent again.
- **Tags** can supply input sequences, snippet variables and notification settings across groups.
  They don’t change sign-in details.
- **Profiles** keep their own address, username, port forwarding rules and AI access.
  A profile’s own named sequence or variable takes precedence over a group’s, then tags and application defaults follow.

For a command that varies by Linux distribution, choose **Connections → Tags → Detect Platform…** and review the proposed tag.
For example, `systemctl status @@{platform_ssh_unit}@@` uses `ssh` on Debian and `sshd` on the RHEL family by default.

## Keep secrets out of templates

Normal sequences and snippet variables are plain text.
For a password requested by a remote program, check the program’s prompt and the target session first.

- **Use once.** Open **Session → Input Sequences → Send One-Off Sensitive Text…**.
- **Use again.** Create a **Sensitive** entry on the profile’s **Input Sequences** page.
  Use **Set Value** and choose a PIN when prompted.
  Settings keep a reference to the vault entry.
- **Send from the keyboard.** Tap **Shift** twice and type `+` to find the connected session’s saved sensitive entries.
  Enter sends the selected value.
  Use **Lock Vault** when you’re done.

The remote program can still display or record what you send.
Use a trusted password prompt and avoid putting a secret on a shell command line.
