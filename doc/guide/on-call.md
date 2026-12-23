[Audatty](../../README.md) / [Guides](README.md)

# Audatty for on-call engineers

The pager says checkout is failing.
You need to compare recent errors on staging and production.
One production machine still uses the old directory layout, and all three machines show the same shell prompt.

**Put those differences in the saved connections while things are quiet.**
When the alert comes, you can ask for **Recent errors** on any of the three servers.

## Give the team’s servers a common setup

Group connections by environment and tag the web servers in both groups **Web**.
The groups supply their own sign-in settings and log paths.
The tag supplies one saved command.
Override just the path on the older production machine.

![The Web tag supplies Recent errors. Staging and Production supply different paths. Web 02 overrides its group with the legacy path.](log-paths.svg)

Now a change to the shared command takes one edit.
A change to the production log directory takes one edit too, and the older machine keeps its exception.
[Set up the example and inspect the resulting commands](reuse.md).

If you already maintain server lists elsewhere, you can [use named OpenSSH hosts](start.md#use-your-openssh-config) or load a team inventory from a JSON file.
Search **File inventory** in the built-in help for the format.

## Get to the right terminal under pressure

Open a [saved workspace](sessions.md#reopen-the-same-set-tomorrow) for checkout and review which connections to start.
Tap **Shift** twice, type `.` and narrow the list by session name.
Check the account and host in the header.
A [production marking](sessions.md#mark-production) adds a red border and forces review of pastes that raise warnings.

![The production session header shows a red PROD badge, the account and host, and the bell and input controls](../../app/src/main/help/en/img/screens/session-toolbar.png)

For a log you only want to watch, disable keyboard and mouse input from the session header.
You can still scroll, select and copy.
Use the bell to get one alert when a quiet session produces fresh output.

## Answer a sudo prompt with several sessions open

When you need elevated access to read a log, [sudo Askpass](shell.md#answer-sudo-prompts-on-your-desktop) opens a local dialog if sudo asks for a password.
Check the verified SSH destination and the command reported by the server before choosing a vault entry.
You can leave the log path on your clipboard.

![The sudo whoami example shows the verified SSH destination and the selected Web operations vault entry](sudo.png)

## Check a fix before moving on

After an SSH upgrade, choose **Tools → Canary Probes…** and select **SSH service state**.
Check staging first and review the result before continuing to the other machines.
A run checks two to four directly connected profiles and makes no changes.

![Canary Probes shows the staging result and waits for a decision before running the remaining profiles](../../app/src/main/help/en/img/screens/canary-verified.png)

In this example, staging passed and the other profiles are still waiting.
Select **Run remaining profiles** to continue.
An active service alone doesn’t prove your account can log in.

If you’re about to change login rules, [arm the Lockout Safety Net](safety-net.md) first.
Its countdown runs on the server even if your connection drops.

**Try it first** with two non-production profiles and [one saved log command](reuse.md#save-the-command-once).
Compare the previews before sending anything.
