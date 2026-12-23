[Audatty](../../README.md) / [Guides](README.md)

# Open a remote development server in your browser

Suppose your web app listens on `127.0.0.1:8080` on a development server.
Opening that address on your laptop reaches your laptop instead.
A **local forward** gives your browser a local address that leads to the remote app through SSH.

![The browser connects to 127.0.0.1:18080 on the laptop. SSH forwards the connection to 127.0.0.1:8080 on the development server.](forwarding.svg)

## Add a rule

1. Select the [saved profile](start.md#save-the-connection) for the development server.
2. Choose **Connections → Edit Profile…**, open **SSH** and select **Add Rule…**.
3. Name the rule **Development web app** and select **Local**.
   Enable **Start with new SSH sessions**.
4. Set **Listen host** to `127.0.0.1` and **Listen port** to `18080`.
   This keeps the listener local to your laptop.
5. Set **Destination host** to `127.0.0.1` and **Destination port** to `8080`.
   Here the address refers to the SSH server itself.
6. Check the two ports against the example, select **Add Rule**, then **Save All**.
   Open a new session with the profile.

<img src="web-rule.png" width="565" alt="Add Forwarding Rule for Development web app with local port 18080 and destination port 8080, both on loopback">

## Watch traffic through the tunnel

Open **Tools → Tunnel Overview…** and select **Development web app**.
Leave the window open while you visit `http://127.0.0.1:18080` in your browser.

![Tunnel Overview with Development web app selected between App database and Metrics. Two clients use the web tunnel, with 12 KiB sent and 512 KiB received.](web-tunnels.png)

The totals at the top cover all three tunnels in this example.
Read the highlighted row to check the web app alone.

- **Source** is the address your browser uses on the laptop, port `18080`.
- **Target** is the address the SSH server connects to, port `8080`.
- **Connected clients** counts current connections.
  One browser can open several.
- **Source → target** shows bytes sent to the app.
  **Target → source** shows bytes returned.

Select **Go to session** to return to the terminal that owns the tunnel.
Closing that session stops its tunnel.
To prevent the rule from starting next time, disable it in the profile and save the change.

## If the page doesn’t load

Check the **Enabled** column in **Tunnel Overview**.
If the listener failed, check whether another program uses port 18080 or whether the SSH server disallows forwarding.
If the tunnel is running, check that the web app is listening on port 8080 on the server.
