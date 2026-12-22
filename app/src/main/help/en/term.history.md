# Command History and shell integration

Command History lists the commands of a session and takes you to their output.

## When to use it

In a long session, the results of earlier commands are buried in the scrollback.

Use Command History to:

- review what you ran during an incident,
- find the failed step in a series of commands,
- copy the output of exactly one command.

![](img/screens/command-history.png)

## Before you start

The shell must mark its commands.
Send **Enable AudaTTY Shell Integration** from {topic:input.snippets}, for Bash 5.1 or later, Zsh or fish.

## Steps

1. Run your commands.
2. Choose {menu:terminal.history}.
   The list shows each command and when it finished.
3. Select a command and select **Show in Terminal** to jump to it.
4. Select **Preview Capture** to copy or save the command, its output or both.
5. Select **Next Failure** to find a command that failed.

## Result

You see the command and output ranges that are still in the terminal history.
**Share with Agent…** and **Share Running Command Watch…** are for AI control, see {topic:ai.control}.

## If it fails

- **The window says that there are no command ranges.** The shell is not sending marks.
  Enable shell integration, or select the text in the terminal instead.
- **A range is unavailable.** The history moved on, or the screen was cleared.

## Related topics

- {topic:term.capture}
- {topic:session.search}
