[Audatty](../../README.md) / [Guides](README.md)

# Audatty for a home server you visit occasionally

It’s been three months since you checked the family backup.
You remember the little Linux box beside the router.
The address, the account name and the command for checking free space are another matter.

**Save those details where you’ll use them next time.**
A single connection called **Home backup** is enough.

## Give the machine a name

[Connect once and save the connection](start.md).
Audatty remembers the address, port and username.
Next time, double-click **Home backup**.
If the server’s identity changes, pause and verify its fingerprint before going further.

## Save a command in your own words

Suppose your backups live under `/srv/backups`.
On Linux, `df -h /srv/backups` shows free space on the filesystem containing that folder.
Use your actual folder path.

1. Select **Home backup** in the connection tree and open **Input Sequences**.
2. Select **New**, name it **Check free space** and leave the type set to **Normal**.
3. Put the command in **Text**, then select **Save Entry** and **Save All**.

   ![The Home backup profile stores df -h /srv/backups under the name Check free space](space.png)

4. In the connected terminal, open **Session → Input Sequences**.
   Check **Target**, choose **Check free space** and select **Send**.
5. Check the line at the shell prompt, then press Enter.
   Look under **Avail** for the free space.

![Sample disk usage with 560G highlighted in the Avail column for the backup drive](free-space.svg)

Here the backup drive has **560G** left.
Next time you only need to remember **Check free space**.
You can do this without installing shell integration.

## Get a file back

To check a backup, try restoring one familiar file into a fresh folder on your computer.
[Open SFTP](files.md) and browse the two folders side by side.

![The backup folder on the left has Recipes.pdf selected. The local restore folder already contains an older copy.](home-copy.png)

Select a file on the server side and check that the copy arrow points toward **Local**.
Bookmark the pair to return to both folders together.
If the file already exists, choose **Keep both** and compare the copies before replacing anything.

## Handle an occasional password prompt

If a remote program asks for a secret, [send it once or use the vault](reuse.md#keep-secrets-out-of-templates).
Keep passwords out of ordinary saved commands.
For help while you work, tap **Shift** twice and type `?` followed by a word such as `copy`.

**Start small** with [one saved connection](start.md#save-the-connection) and one command you often have to look up.
