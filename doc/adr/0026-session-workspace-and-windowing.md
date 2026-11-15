# ADR 0026 — Session Workspace and Windowing

## Status

Accepted.

## Context

Tree navigation, display selection, and AWT keyboard focus have different lifetimes.
Coupling them can cause an arrow key or a delayed connection to redirect keyboard input.
Several live sessions can share a saved profile and report the same remote title.

## Decision

The application assigns a stable ordinal at registration and displays it beside the saved profile name.
Remote titles are secondary and the runtime ID remains the authority for selecting and retiring an exact session.
While a terminal occupies the workspace, tree selection updates the available tree actions.
Enter, double-click, session search activation, and a local open can commit a new workspace view.
Clicking either mounted terminal commits that session.
Profile and group editors retain automatic tree navigation and guard dirty drafts when leaving.

An authorized lifecycle open registers a session in the background.
An authorized select commits the requested session without moving focus to its terminal.
An already focused terminal yields to a local control on an authorized switch.
Compact Mode uses the workspace panel as that control while the connection tree is hidden.
Connection completion updates readiness.
The input label follows the active AWT focus owner, focused window, readiness, and menu selection.
The Swing focus request is asynchronous, so the label does not infer keyboard ownership from an activation request.

Session input and transport remain with the original terminal and coordinator until retirement completes.
Retirement clears active input and MCP selection first, then removes the visible row after cleanup succeeds.

Moving a session reparents its editable view and retains its transport, parser, screen, and input guards.
The move pauses viewport size updates until Swing lays out the destination window.
Closing a detached window returns the terminal to the main workspace.
Closing a session retires the transport and disposes its window.
Main-window actions apply to the main window's displayed terminal, while detached commands retain their own session target.
The detached Command Editor keeps its draft in a session-bound dialog owned by the main frame.
Hiding the editor or returning the terminal retains that draft, and the main window can reopen it once the terminal returns.
The overview and tree shortcuts work from either terminal window.
The overview and MCP selection use the last deliberately activated live session across both types of window.

## References

- [Java 25 focus requests](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Component.html#requestFocusInWindow()).
