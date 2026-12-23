[Audatty](../../README.md) / [Guides](README.md)

# Work across several servers

Suppose you check a web server, a background worker and a database every morning.
[Save a profile](start.md#save-the-connection) for each one.
Double-click each profile to open a terminal, then use the tree on the left to switch between them.

![The Connections tree groups saved servers and their open sessions under Production and Staging](../../app/src/main/help/en/img/screens/connection-tree.png)

## Mark production

Select a saved profile and choose **Connections → Set Profile Environment…**.
Choose **PRODUCTION** and select **OK**.
Look for the badge and red border around that terminal.
For a staging profile, choose **TEST** to get an amber badge.

On production profiles, Audatty asks you to review any paste that triggers a warning.
Check the account and destination in the session header before typing a command yourself.

## Find a message you saw earlier

1. Choose **Session → Find Across Sessions…**.
2. Enter a distinctive part of the message, such as `timeout`, and select **Find**.
3. Select a match and choose **Show Location** to see it in context.

The search covers text still in terminal history.
It skips alternate screens used by some full-screen programs.
If the line has dropped out of history, check the application’s logs on the server.

## Reopen the same set tomorrow

Choose **Audatty → Save Workspace…** and name it **Morning checks**.
Give each session a role, such as **Worker**, and keep **Include window arrangement** selected if you like the current layout.
Select **Review**, check the list and select **Save Workspace**.

Tomorrow, choose **Audatty → Open Workspace…** and select **Morning checks**.
Review the connections and accept the ones you need.
These are fresh connections.
A workspace retains neither passwords nor terminal output.

To give those profiles the same commands with different paths, [set up a shared input sequence](reuse.md).

## Reach a private server

Some private servers only accept connections through a jump server, also called a bastion.
Use **Open via Route…** on the destination profile to connect through up to four bastions.
Each hop needs a trusted, saved host key.
Have the bastion accounts, private key files and independently verified fingerprints ready.

Select **Review Path** and check every address and fingerprint in order.
Choose **Open Route** only if they match.
You review the path again for each new connection.
SFTP and probes require a direct connection.
