[Audatty](../../README.md) / [Guides](README.md)

# Download a log without overwriting yesterday’s copy

SFTP transfers files over SSH.
Start with a [direct SSH connection](start.md#connect) and a file you have permission to read and store locally.
SFTP opens its own connection and is unavailable through a jump server route.

## Spot the freshest log

Choose **Session → Open SFTP…**.
Open the server’s log folder on the left and your local destination on the right.
The symbols beside **Modified** let you spot recent changes without comparing every timestamp.

![The selected access.log on the server has a green circle. The local copy from yesterday has no marker. Two other remote logs have blue half-circles.](log-age.png)

- **Green circle** — Modified less than an hour ago.
- **Blue half-circle** — Modified at least an hour ago but less than 24 hours ago.
- **No marker** — Check the timestamp.
  Files last modified 24 hours ago or earlier have no marker.

Here, the server’s `access.log` changed just minutes ago.
The local folder already contains yesterday’s copy under the same name.

## Keep both copies

1. Select the remote `access.log` and press **F5** or select **Copy →**.
2. Check **From** and **To** in the review.
   If a file with the same name already exists, choose **Keep both** to preserve your earlier download.
3. Start the copy and watch the queue.
   When it finishes, check the local pane for the new file.

To upload instead, select a file in the local pane and check that **To** names the intended server and folder.
For small text files you can compare the copies before deciding whether to replace one.

If the shell works but SFTP won’t open, ask whether the server permits SFTP for your account.
If just one file fails, check read access at the source and write access at the destination.
