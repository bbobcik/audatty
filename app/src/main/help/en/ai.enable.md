# Turn on AI access and authorize a client

Start the local endpoint, give chosen profiles access and approve your AI client.

## When to use it

No AI tool can reach Audatty until you start the endpoint and allow the client.

Do this when you want to:

- connect an AI assistant or agent that runs on your computer,
- give it only the servers that its task needs.

![](img/screens/settings-ai-access.png)

## Before you start

Read {topic:ai.overview}.

## Steps

1. Choose {menu:application.preferences} and open **AI Access**.
2. Tick **Enabled**, and choose the **Authorization** mode.
3. Select **Save**.
4. Restart Audatty.
5. For each profile that the client may use, open its **AI Access** page, choose **MCP access** and select **Save All**.
6. Point the client at `http://127.0.0.1:37701/mcp`, or at the port that you chose.
7. With **Approval Dialog**, select **Allow** when Audatty asks about the client.

## Result

The client can use the profiles that you allowed.

| **Authorization** | Effect |
|---|---|
| **Approval Dialog** | You approve each client, which is the default |
| **Token** | The client sends a token that you create in {menu:ai.status} |
| **None** | Clients can read, but cannot control, send input or run probes |

**Allow all local MCP clients for this run** approves later local clients without asking, so tick it only if you trust every program on your computer.
An approval expires after fifteen minutes.

A permanent token is shown once, so copy it then.
**Rotate Token** replaces it and **Revoke Token** removes it.

## If it fails

- **The client cannot connect.** Check that Audatty was restarted, the port, and {menu:ai.status}.
- **The client is refused.** Check the authorization mode and the token header, `X-Audatty-MCP-Token` by default.

## Related topics

- {topic:ai.control}
- {topic:ref.storage}
