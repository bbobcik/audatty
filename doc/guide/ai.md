[Audatty](../../README.md) / [Guides](README.md)

# Let an AI assistant check session status

Suppose you want to ask “Which of my lab sessions are connected?” without letting the assistant type into them.
Audatty supports local clients that speak the Model Context Protocol (MCP).
This feature is off by default.

## Give one profile read-only access

1. Start with a [saved lab profile](start.md#save-the-connection).
   Choose **Audatty → Settings… → AI Access**.
2. Select **Enabled**, choose **Approval Dialog** for authorization, save and restart Audatty.
3. Select the lab profile and choose **Connections → Edit Profile…**.
   On **AI Access**, set **MCP access** to **Read Only** and select **Save All**.
   Leave other profiles **Off**.
4. Open a session with that profile.
   In your local client, add a Streamable HTTP MCP server at `http://127.0.0.1:37701/mcp` if you kept the default port.
5. Approve only the connection you initiated.
   Leave **Allow all local MCP clients for this run** unchecked.

Ask the client to list the visible sessions and their status.
If it connects but the lab session is missing, check the profile’s **MCP access** setting.
If it can’t connect at all, check the port and whether you restarted Audatty.

## Read-only permissions

**Read Only** exposes redacted profile and session information.
The client can’t type into the terminal, run probes or read raw terminal history.
Check what your AI client sends to its provider before sharing details about your network.

To hide the profile again, set its access to **Off** and save.
To turn off the whole endpoint, clear **Enabled** in settings, save and restart.

## Review commands before they run

If you want the assistant to suggest a command, the separate **Reviewed commands and probes** profile setting lets you inspect and edit its proposal.
Select **Run Reviewed Command** to submit it, or close the window to decline.
In Command History, **Share with Agent…** lets you check the excerpt and recipient before sharing output.

**Control And Probes** allows a client with a control grant to run commands as your account.
Choose this level only if you intend to delegate that authority.

For control grants and the available tools, see the [MCP server reference](../components/mcp/server.md).
