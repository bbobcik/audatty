# AI Access settings

These settings turn the local AI endpoint on and decide how a client is authorized.

![](img/screens/settings-ai-access.png)

## Open it

Choose {menu:application.preferences} and open **AI Access**.

## Controls

| Control | Meaning |
|---|---|
| **Enabled** | Starts the endpoint after the next restart |
| **Bind address**, **Port** | Where the endpoint listens on your computer |
| **Authorization** | **None**, **Token** or **Approval Dialog** |

Select **Save**, and restart Audatty for the change to take effect.

## Defaults and limits

- AI access is off.
- The default port is 37701, and the default authorization is **Approval Dialog**.
- Turning AI access on shows no profile to a client until you set **MCP access** on that profile.

## Related topics

- {topic:ai.enable}
- {topic:ai.overview}
