# Rename, move, delete and view remote files

Change files on the server from the SFTP view, and read small text files without downloading them.

## When to use it

After a transfer there are often small things to fix, and a wrong command in the shell can remove too much.

Use these actions to:

- check the content of a file before you download it,
- rename a file before you replace it,
- delete old files after you have seen the list of them.

## Before you start

Open {topic:files.browse} and select the entries in a remote pane.

## Steps

1. To read a text file, press **F3** or select **View**.
   Up to 256 KiB of UTF-8 text is shown.
2. To change entries, select **Actions** and choose **New folder**, **Rename**, **Move** or **Delete**.
3. Enter the new name or destination.
4. Read the review, which lists every change.
5. Confirm it.

## Result

The pane shows the new state.

**Delete** removes files from the server for good.
To delete a folder that has contents, you must choose the recursive review.
Another program can change the files between the review and the change.

## If it fails

- **The destination already exists.** Choose another name.
- **The folder changed after the review.** Refresh and review again.
- **The server did not confirm the change.** Refresh before you try again.

## Related topics

- {topic:files.browse}
- {topic:trouble.sftp}
