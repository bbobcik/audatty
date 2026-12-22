# OpenSSH profiles and local overlays

Audatty lists the hosts of your OpenSSH configuration file, so that you can open them without creating profiles.

## When to use it

You may already keep your servers in an OpenSSH configuration file for the `ssh` command.
Typing them again would give you two lists that drift apart.

This lets you:

- start with the servers that you already set up,
- keep the file as the only list and add only what Audatty needs,
- copy a single host to a profile when it needs different settings.

## What the local overlay is

The overlay is the set of settings that Audatty keeps for one OpenSSH host, on top of what your file says.
Audatty never writes to the OpenSSH file, so your additions need a place of their own, which is the Audatty settings file.

| Comes from your OpenSSH file, read-only in Audatty | Can be added in the overlay |
|---|---|
| Host, port, user name and key file | Appearance, terminal settings, shell timeout, notifications, input sequences and snippet variables |

When you open the host, Audatty takes the connection values from the file and adds your settings to them.
The overlay belongs to the name in the `Host` line.
If you rename that entry in the file, the host appears without your settings.

A local copy is different from an overlay.
It is a new profile that holds its own host, port and user name, and later changes to the file do not reach it.

## Before you start

You need a `config` file in the `.ssh` folder of your home folder, with at least one named `Host` entry.

## Steps

1. Start Audatty.
   The **OpenSSH config** group in the tree lists the hosts.
2. Select a host and open its **Effective settings** page.
   The page shows the values that Audatty read and the directives that it cannot apply.
3. To add appearance, shell timeout or other Audatty settings, edit them on the other pages and select **Save All**.
   Audatty stores them in its own settings, and your OpenSSH file stays as it was.
4. To get a profile that you can edit completely, right-click the host and choose **Copy to Local Profile…**.
5. Choose a name and a group, and select **Copy Profile**.

## Result

The host opens like any other profile.
A local copy is independent of the file, and AI access is off for it.

## If it fails

- **No hosts are listed.** The file is read when Audatty starts, so restart Audatty after you change it.
- **The group reports that the source is unavailable.** Check that the file can be read and is correctly formatted.
- **A connection stops with a redirect or proxy reason.** A rule in the file changes the destination or requires a proxy, which Audatty does not apply to that operation.
  Compare the host, port and account on the **Effective settings** page with the rule.

## Related topics

- {topic:conn.profile}
- {topic:trouble.log}
