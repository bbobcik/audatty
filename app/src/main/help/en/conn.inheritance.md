# How settings are inherited

A profile takes each setting from the nearest place that defines it, so that you set shared values once.

## Why it matters

Servers that belong together usually need the same settings.
Inheritance lets you define them once and change them in one place, while a single server can still differ.

This helps you to:

- give all servers of one customer the same color,
- set one sign-in method for a team's servers,
- find out why one server behaves differently from its neighbors.

![](img/inheritance.svg)

## The order

For a setting that can be inherited, Audatty uses the first value it finds in this order:

1. The profile.
2. The group that contains the profile.
3. The groups above it, up to **Connections**.
4. The application setting in {menu:application.preferences}.

A blank field, or the choice **Use inherited**, means that the value comes from further up.

## See where a value comes from

Select a profile and open its **Effective settings** page.
It lists the value in use for each setting and the place it comes from.

## What is not inherited

The name, host, port, user name and port forwarding rules belong to the profile alone.

## Exceptions

- **Notifications** also consider the profile's tags, after its groups.
- **Input Sequences** and **Snippet Variables** combine entries from several places, and the nearest place wins for each name.
- A display-specific appearance wins over the ordinary appearance of the same place.
- Running sessions keep the terminal history size and paste policy that they opened with.

## Related topics

- {topic:conn.profile}
- {topic:settings.profile}
- {topic:term.appearance}
