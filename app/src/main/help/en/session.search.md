# Find in one terminal or across sessions

Search the text that your terminals have shown, without sending anything to the server.

## When to use it

The line that you need has scrolled away, or you do not remember which server showed it.

Search to:

- find an error message in a long output,
- find which of your servers printed a warning,
- go back to a command that failed.

![](img/screens/find-across.png)

## Before you start

Open at least one session.

## Steps

1. To search one terminal, choose {menu:terminal.find} or press {key:terminal.find}.
2. Type the text, and select **Next** or **Previous**.
   The match is selected and scrolled into view.
3. To search all sessions, choose {menu:session.search}.
4. Enter up to 128 characters and select **Find**.
5. Select a result and select **Show Location**.
   Audatty shows that session at the match.

## Result

The search in one terminal is case-sensitive and matches text within one line.
**Command blocks only** and **Recent command failures** narrow the search across sessions to commands that shell integration marked.

## If it fails

- **A location is no longer available.** New output pushed it out of the history.
  Search again.
- **Nothing is found in a full-screen program.** The search across sessions skips alternate screens.

## Related topics

- {topic:term.history}
- {topic:term.selection}
