# Session Inspector

The Session Inspector shows what Audatty knows about a session and where each fact comes from.

![](img/screens/session-inspector.png)

## Open it

Choose {menu:session.inspector}, or press {key:session.inspector}.

## Controls

**Summary** shows the destination, the connection state, the working directory and the last exit status.
**Technical details** shows the server's identification and the negotiated algorithms.
**Review SFTP Directory** checks a directory that the shell reported, and then opens SFTP there.
**Open SFTP…** opens SFTP without that directory.

## Defaults and limits

- Working directory and exit status appear only with shell integration.
  Without it they are **Unknown**.
- These values come from the server, so treat them as information and not as proof.

## Related topics

- {topic:input.snippets}
- {topic:files.browse}
- {topic:trouble.live}
