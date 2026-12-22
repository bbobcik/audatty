# Use the Application Log

The application log records what Audatty did and why something failed.

## When to use it

An error window says what failed, but not always what led to it.

Open the log to:

- find the reason code of a failed connection or save,
- collect details for your administrator,
- see what happened just before a problem.

![](img/screens/application-log.png)

## Before you start

Note the time of the problem.

## Steps

1. Choose {menu:help.log}.
2. Use **Show from** and **Filter text** to narrow the list.
3. To record more detail, set **Recording level** to **DEBUG** and repeat the problem.
4. Select a record and select **Details**.
5. Set the level back to **INFO**.

## Result

You see the operation, a reason code and what you can do next.
DEBUG and TRACE end by themselves after 15 minutes.
The same records are in files in the `logs` folder of `.audatty`.

## If it fails

- **The log file cannot be written.** Check the free space and the permissions of the folder.

Read records before you send them to someone, because they name your servers and accounts.

## Related topics

- {topic:trouble.evidence}
- {topic:ref.storage}
