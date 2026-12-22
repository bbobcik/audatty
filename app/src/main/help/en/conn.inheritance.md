# How settings are inherited

A profile takes each setting from the nearest place that defines it, so that you set shared values once.

## Why it matters

Servers that belong together usually need the same settings.
Inheritance lets you define them once and change them in one place, while a single server can still differ.

This helps you to:

- give all servers of one customer the same color,
- set one sign-in method for a team's servers,
- give every web server the same saved commands, wherever it is in the tree,
- find out why one server behaves differently from its neighbors.

## Three places to set a shared value

- A **group** passes its settings to every profile below it.
- A **tag** passes some settings to every profile that carries it, see {topic:conn.tags}.
- The **application settings** apply to every profile that has nothing nearer.

Tags pass on only **Notifications**, **Input Sequences** and **Snippet Variables**.
They never change how a session signs in or how its terminal looks.

![](img/inheritance.svg)

## Sign-in and terminal settings

For authentication, appearance, terminal behavior and shell timeout, Audatty uses the first value that it finds:

1. The profile.
2. The group that contains the profile.
3. The groups above it, up to **Connections**.
4. The application settings in {menu:application.preferences}.

A blank field, or the choice **Use inherited**, means that the value comes from further up.

## Notifications

Audatty takes one whole notification policy, from the first place that has its own:

1. The profile.
2. The groups, the nearest first.
3. The tags of the profile.
4. The application settings.

## Input sequences and snippet variables

These are collected from all places, so a profile ends up with the sum of them.
When two places use the same name, the nearest one wins: the profile, then the groups, then the tags, then the application.

For example, the group **Production** defines the variable `log_dir` as `/var/log/app`, and the tag **Web server** defines `log_dir` and `service`.
A profile in that group with that tag gets `log_dir` from the group and `service` from the tag.

A `.env` file next to a local snippet ranks after the tags and before the application variables.

## Which tag wins

A group always comes before a tag, even a tag that you put directly on the profile.
Among the tags, the order is:

1. Tags that you put on the profile itself.
2. Tags that a group passes to the profile, the nearer group first.
   A parent of a tag, set in **Tag Relationships**, counts as one step further away than the tag under it.

Two tags at the same step have no order that you can choose.
Define a value on only one of them, or on the profile.

## See where a value comes from

Select a profile and open its **Effective settings** page.
It lists the value in use for each setting and the place it comes from.
The **Snippet Variables** page of a profile shows each value in use and names its source.
The **Input Sequences** window of a session names the source of each entry.

## What is not inherited

The name, host, port, user name, startup command, port forwarding rules, keepalive settings and AI access belong to the profile alone.

{menu:tags.copy-timeout} is not inheritance.
It copies the shell timeout settings into each profile with the tag once, and later changes to the source do not follow.

## Also note

- A display-specific appearance wins over the ordinary appearance of the same place.
- Running sessions keep the terminal history size and paste policy that they opened with.

## Related topics

- {topic:conn.profile}
- {topic:conn.tags}
- {topic:settings.profile}
- {topic:term.appearance}
