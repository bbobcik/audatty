# Tags and tag relationships

Tags label profiles and groups, so that you can filter them and give them shared settings.

## When to use it

A server has one place in the tree, but it has several traits, such as its role, customer and location.
Tags cut across the groups.

Use tags to:

- find all database servers, wherever they are in the tree,
- give the same saved commands to every web server,
- filter by a combination, such as the database servers of one customer.

![](img/screens/tag-manager.png)

## Before you start

You need at least one profile.

## Steps

1. Choose {menu:tags.manage}.
2. Select **New Tag…**, enter a name, choose a color and select **OK**.
   The tag appears in the list.
3. Close the window.
4. Select one or more profiles or groups in the Connections tree.
5. Choose {menu:tags.edit}.
6. Tick the tags that you want, and select **Save Tags**.
   Colored tag icons appear after the names in the tree.

## Result

In the Connections tree, each tag of a profile is a small label-shaped icon in the tag's color, after the name.
Point at an icon to see the tag's name.
The color of the server icon before the name is the environment, not a tag, see {topic:conn.environment}.

![](img/screens/connection-navigator.png)

You can filter by the tag in {topic:conn.find}.
A tag on a group also applies to every profile in that group.

To place one tag under another, choose {menu:tags.relationships}.
A profile with the child tag then also matches filters for the parent.
The same window defines a predicate, which is a named combination of tags that views can filter by.

A tag can carry **Input Sequences**, **Notifications** and **Snippet Variables** for everything that it labels.
{menu:tags.copy-timeout} copies the shell timeout settings of the selected profile or group to all profiles with a tag.

A tag can also state the Linux **Platform** of its servers, such as Debian or the RHEL family.
Set it with **New Tag…** or **Rename or Recolor…**, and add the **Version** of the release if you know it.
Choosing a platform for a new tag suggests its name.
Connections with the tag then get variables for their platform, see {topic:input.variables}.
A platform that this Audatty version does not know is shown as **Unrecognized platform** and is kept until you choose another.

## Detect the platform of a server

1. Select one saved profile or one of its sessions.
2. Choose {menu:tags.detect-platform}.
   Audatty makes its own connection, as Connection Probes does, and reads `/etc/os-release`.
3. Read the detected platform and the change that Audatty suggests.
4. Select **Apply Platform**, or **Cancel** to keep everything as it is.

Depending on your tags, Audatty assigns a tag that states the platform, creates one, or sets the platform on a tag with the suggested name.
It removes another platform tag only from this connection, and names what the connection loses with it.
Nothing is saved before you approve the change.

Derived distributions such as Linux Mint are not supported.
RHEL 6 and other old releases have no `/etc/os-release`, so choose their platform by hand.

## If it fails

- **Edit Tags says that there are no tags.** Create one in **Manage Connection Tags** first.
- **A command asks you to select a profile or group.** Select a saved item in the tree.
- **A tag cannot be moved below another.** The other tag is already below it, so choose a different parent.
- **The platform could not be detected.** Check that the profile can connect, or choose the platform by hand.
- **The distribution is not supported.** Choose the closest platform by hand, or set the variables yourself.
- **The connection or its tags changed.** Run the detection again.
- **A tag cannot be deleted.** A saved view or predicate refers to it.
  Change or delete that view or predicate first.

Deleting a tag removes it, and its input sequences, from every profile and group.

## Related topics

- {topic:conn.find}
- {topic:conn.inheritance}
- {topic:session.keepalive}
