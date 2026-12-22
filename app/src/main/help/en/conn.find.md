# Find saved connections, views and facets

**Find Saved Connections** searches all your profiles by name, account, host, group and source.

![](img/screens/find-connections.png)

## Open it

Choose {menu:connection.find}, or press {key:connection.find}.

## Controls

| Control | What it does |
|---|---|
| **Search** | Narrows the list while you type |
| **Tag** | Lists only profiles with the chosen tag |
| **Filters & Views…** | Sets filters by tag, source, group and facet, and saves them as a view |
| **View Details…** | Shows the selected match without opening it |
| **Reveal in Tree** | Shows the profile in the Connections tree |
| **Open Session** | Connects to the selected profile |

Use the Up and Down keys to choose a result, and Enter to open it.

## Defaults and limits

- A saved view stores a filter under a name, and it does not store a list of results.
- **Facets** describe a profile: its environment, site and roles.
  You can filter by a value, or by whether the value is unknown, out of date or not set.
- In a filter, `env::prod`, `site::Prague` and `role::database` are short forms of facet values.
- Favorites keep their place even when their source is unavailable.
- If a message says that a connection reference is unavailable, search for the profile here and choose the current one by its source.
- A view that refers to a deleted tag or predicate cannot be saved until you change that filter.

## Related topics

- {topic:conn.tags}
- {topic:conn.environment}
- {topic:conn.file-inventory}
