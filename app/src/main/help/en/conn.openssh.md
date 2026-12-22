# OpenSSH profiles and local overlays

Audatty lists the hosts of your OpenSSH configuration file, so that you can open them without creating profiles.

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

## Related topics

- {topic:conn.profile}
- {topic:trouble.log}
