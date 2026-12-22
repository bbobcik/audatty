# Input Sequences

An input sequence is saved text that you can send to a session whenever you need it.

## When to use it

You type the same commands again and again, often with a small difference each time.

Save a sequence for:

- a long diagnostic command that is hard to remember,
- a command that needs a different number or name at each use,
- a secret that a program asks for, stored as a sensitive entry.

![](img/screens/input-sequences.png)

## Before you start

Decide where the entry belongs.

| Scope | Where you edit it |
|---|---|
| Everywhere | The **Input Sequences** page of {menu:application.preferences} |
| A group or profile | Its **Input Sequences** page |
| A tag | The **Input Sequences** tab of {topic:conn.tags} |

## Steps

1. Open the **Input Sequences** page at the scope and select **New**.
2. Enter a **Name** and the **Text**.
3. For a secret, choose **Sensitive** under **Type**, so that its value goes to the vault.
4. Select **Save Entry**, and then save the page with **Save** or **Save All**.
5. Show a session and choose {menu:session.inputSequences}, or press {key:session.inputSequences}.
6. Select the entry and select **Send** or **Send + Enter**.

## Result

The text goes to the session named at **Target**, after the usual paste review.

When several scopes have the same name, the profile wins, then the closest group, the best matching tag and the application.

Use `${text:name}`, `${word:name}` or `${integer:name}` in the text to ask for a value at each use.
Audatty quotes `${text:name}` as one shell argument, and you review the result before it is sent.

## Variables

A sequence that is not sensitive can use the same `@@{name}@@` expressions as a snippet, such as `systemctl status @@{platform_ssh_unit}@@`.
To install a package on any platform, use `sudo @@{platform_pkg_install@R:?}@@ ${word:package}`.
{topic:ref.snippet-variables} lists the variables and the expressions.

- The values come from the saved profile of the target session, its groups and its tags, not from a `.env` file.
- `audatty_shell` is not available, because a sequence is not written for one shell.
- Audatty quotes each value for a POSIX shell, so write no quotes around an expression.
- A variable without a value or a default stops the send before you are asked for anything.
- To send `@@{` as text, write `\@@{`.

**Review Procedure** shows the complete text and, when a tag gives one, the platform.
The platform describes the saved profile, so check it after `ssh` to another host or inside a container.

## If it fails

- **A value does not match its type.** Enter a whole number for `integer`, and a simple word for `word`.
- **A variable has no value.** Set it on the profile, a group or a tag, or write a default such as `@@{name:-text}@@`.
- **The entry shows that it has no saved value.** Select **Set Value…**.

## Related topics

- {topic:trust.sensitive-text}
- {topic:input.editor}
- {topic:ref.snippet-variables}
