# Paste and paste review

Audatty checks pasted text before it reaches the shell, because a line break can run a command at once.

## When to use it

Text from a web page, a chat or a document can hold more than you see, and the shell acts on it at once.

The review protects you when you:

- copy commands from instructions that you did not write,
- paste into a production server,
- paste several lines that need a change before they run.

![](img/screens/paste-review.png)

## Before you start

Copy the text, and check that the right session is showing.

## Steps

1. Press {key:terminal.paste} or Shift+Insert, or choose {menu:terminal.paste}.
2. If **Review Paste** appears, check **Target** at the top.
3. Read the warnings.
4. Edit the text if you need to.
   **Paste Options** can remove the final line break, paste line by line or move the text to the Command Editor.
5. Select **Paste**, or **Cancel** to send nothing.

## Result

The text is sent as you reviewed it.
Editing it does not change your clipboard.

The **Paste policy** setting decides what happens to text with several lines:

| Policy | Effect |
|---|---|
| **Confirm multiline paste** | Shows the review. This is the default. |
| **Paste immediately** | Sends without asking, except for production profiles with warnings |
| **Reject multiline paste** | Does not send |

## If it fails

- **Paste stays unavailable.** Audatty is checking your edit, or the text is not allowed by the policy.
- **The window says that the session changed.** Close it and paste again.

## Related topics

- {topic:input.editor}
- {topic:conn.environment}
