# Approve, watch and stop AI control

Decide what a client runs, see what it receives and end its control.

## When to use it

A command that an assistant proposes can be wrong or harmful, so the decision stays with you.

Use these actions to:

- check each command before it runs,
- share only the output that the client needs,
- stop everything at once when a client does something unexpected.

## Before you start

The profile needs a control access level, see {topic:ai.overview}.

## Steps

1. When **MCP Access Request** appears, check the name of the client, then select **Allow** or **Deny**.
2. When a proposed command opens, read all of it and edit it if needed.
3. Select **Run Reviewed Command** to run it, or close the window to decline.
4. To share output, open {menu:terminal.history}, select one command and select **Share with Agent…**.
5. Check the exact text and recipient, then select **Share**.
6. To stop all control, choose {menu:ai.reset}.

## Result

A grant of control lasts five minutes and applies to one session.
Changing the profile's access level, its destination or the session ends it.

**Reset AI Access** ends approvals and grants, and cancels queued actions.
A command that is already running on the server keeps running.

Shared excerpts are kept for ten minutes.

## If it fails

- **Share with Agent is refused.** The client needs control of that session first.
- **You are not sure whether a command ran.** Look at the terminal before anything is repeated.

## Related topics

- {topic:ai.status}
- {topic:term.history}
