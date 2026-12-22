# Tags and tag relationships

Tags label profiles and groups, so that you can filter them and give them shared settings.

![](img/screens/tag-manager.png)

## Before you start

You need at least one profile.

## Steps

1. Choose {menu:tags.manage}.
2. Select **New Tag…**, then enter a name and choose a color.
   The tag appears in the list.
3. Close the window.
4. Select one or more profiles or groups in the Connections tree.
5. Choose {menu:tags.edit}.
6. Tick the tags that you want, and select **Save Tags**.
   Colored tag icons appear after the names in the tree.

## Result

You can filter by the tag in {topic:conn.find}.
A tag on a group also applies to every profile in that group.

To place one tag under another, choose {menu:tags.relationships}.
A profile with the child tag then also matches filters for the parent.
The same window defines a predicate, which is a named combination of tags that views can filter by.

A tag can carry **Input Sequences**, **Notifications** and **Snippet Variables** for everything that it labels.
{menu:tags.copy-timeout} copies the shell timeout settings of the selected profile or group to all profiles with a tag.

## If it fails

- **Edit Tags says that there are no tags.** Create one in **Manage Connection Tags** first.
- **A tag cannot be deleted.** A saved view or predicate refers to it.
  Change or delete that view or predicate first.

Deleting a tag removes it, and its input sequences, from every profile and group.

## Related topics

- {topic:conn.find}
- {topic:conn.inheritance}
- {topic:session.keepalive}
