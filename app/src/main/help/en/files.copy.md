# Copy files and resolve conflicts

Every copy is reviewed before it starts, so that nothing is replaced by surprise.

## When to use it

A copy that silently replaces a file can destroy the only good version of it.

You copy files to:

- collect logs from a server,
- deploy new files and keep or replace the old ones on purpose,
- move a folder from one server to another.

## Before you start

Open {topic:files.browse} and go to the source and destination folders.

## Steps

1. Select files or folders in one pane.
2. Press **F5**, or select the **Copy** button.
3. Check **From** and **To** in the review.
4. For each file that already exists, choose **Skip**, **Replace** or **Keep both**.
   Small text files can be compared first.
5. Start the copy.
   The queue shows its progress.

## Result

The files appear in the destination pane.
You can cancel a running copy and retry items that the queue offers.
A transfer that takes ten seconds or more shows a notice when it finishes.

You can also drag one remote file onto **Drop here to review a download**.

## If it fails

- **An item failed.** See {topic:trouble.sftp}.
- **You closed the window with copies pending.** Audatty asks, then cancels them and removes unfinished files.

Keep the local destination folder in place while a download runs.

## Related topics

- {topic:files.browse}
