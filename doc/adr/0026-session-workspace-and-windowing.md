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
Open Session on a selected saved profile is the operator's decision to open that profile.
Authentication, host verification, inventory freshness checks, and current-target checks still apply.
Review remains part of launcher references and saved workspace restoration.

The normal workspace has a compact left strip for workspace commands, opening or finding connections, and editing the selected tree row.
Tree actions stay in place and are disabled when the tree is hidden or the selection does not support them.
Compact Mode hides the strip and optional panels while the menu and its shortcut provide a way to restore them.
The terminal header retains the session identity and environment and the status bar uses a smaller type size for supplemental information.
The session header includes session-bound action buttons in both docked and detached windows.
When the header needs room for the session identity and keyboard input status, buttons move from the end of the toolbar into its overflow menu one at a time.
The keyboard status uses a fixed-width icon with an accessible state description, so changing focus leaves the toolbar in place.
The main menu keeps everyday commands at the top level and uses submenus only for Organize, Tags, Selection, Shell, and Presentation Keystrokes.
Commands that act on the selected session, including Session Inspector, belong to the Session menu, and the detached window menu follows the same grouping.
Workspace commands belong to the Audatty menu because opening a workspace restores connections.
The View menu controls the persisted toolbar preference, and Compact Mode hides it until the normal layout is restored.
Terminal padding is an application appearance setting measured inside the session border and participates in the viewport, cursor, and pointer geometry.
Application, profile, and group editors use left-side categories and share a single set of commit controls per editor.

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
Those main-window commands name the displayed session, and the connection tree marks its row, because the highlighted row can differ.
The detached Command Editor keeps its draft in a session-bound dialog owned by the main frame.
Hiding the editor or returning the terminal retains that draft, and the main window can reopen it once the terminal returns.
The overview and tree shortcuts work from either terminal window.
The overview and MCP selection use the last deliberately activated live session across both types of window.

## Workspace profiles and display changes

A workspace profile contains ordered connection slots and may include arrangements for several monitor setups.
A slot has its own identity so two live terminals from the same connection can have distinct roles.
Explicit profile opens review each connection and apply a saved arrangement after at least one connection is admitted.
The startup overview lists up to five workspace profiles by recent use.
Startup restores the anonymous window arrangement and starts zero SSH connections through that restore.

A monitor setup is identified by display positions, logical and physical dimensions, scaling, and the primary display.
The application samples public AWT screen information and retains the latest stable arrangement before applying a change.
A loaded named workspace restores the destination's in-memory arrangement first, then its saved arrangement, and otherwise adapts the outgoing arrangement to the new screens.
These placements operate on live windows and leave their SSH transports connected.
On Windows, the main window uses the system title bar to keep its frame controls and content aligned through display scaling changes.
After the main window resizes or the display configuration changes, Audatty revalidates and repaints the main window and menu bar and requests a Windows caption redraw.
Terminal viewport changes settle before resizing the local screen and notifying SSH, so intermediate dimensions do not crop the terminal buffer.
An explicit save writes the current and cached arrangements together.
Without a loaded named layout, the application automatically saves anonymous shell geometry per setup.
On Windows, application Display Appearance can independently enable automatic capture of the main window's normal position for a physical display.
On startup or after a settled monitor setup change, that position is a fallback when the setup has no exact workspace arrangement.
Fallback placement prefers the last-used eligible monitor and retains the size and maximized state supplied by workspace placement.

SFTP and Terminal Capture remember their bounds separately for each monitor setup.
Session SFTP can instead mount over the session viewport while leaving its header and terminal dimensions in place.
The session SFTP action moves the same workspace and queue between the two hosts.
Moving the terminal preserves its mounted SFTP overlay.
Entering terminal full screen places an open SFTP overlay in its separate window without taking terminal focus.
The View menu recovers inaccessible windows through **Reset Window Positions**.
The same command is available with Ctrl+Shift+F12 while an Audatty window owns focus.

## Terminal Full Screen

Alt+Enter moves the displayed terminal into an undecorated utility window owned by the source window.
The utility window opens on the source monitor and the source window represents the session in Windows Alt+Tab and the taskbar.
The editable terminal and its configured border fill the monitor.
Alt+Enter, Terminal Full Screen in the window menu, and Enter Full Screen or Exit Full Screen in the terminal context menu toggle the same state.
When another application takes foreground focus, the terminal returns to its original docked or detached view without taking focus back.
Full screen resumes on the source monitor when an Audatty workspace or detached terminal window regains focus.
Exiting full screen explicitly restores the terminal to its original view and returns keyboard focus.
Moving or closing the session, replacing its workspace view, or shutting down exits full screen.
The application keeps one full-screen terminal at a time and starts with normal window placement.

## Desktop Lifecycle

Register `SystemSleepListener` when the platform advertises `APP_EVENT_SYSTEM_SLEEP`.
The Temurin 25.0.2 Windows 11 runtime advertises this action and `APP_EVENT_USER_SESSION`.
On suspend, seal the vault and invalidate terminal connection attempts before transport teardown.
On wake, wait briefly for interfaces to settle and apply the operator's reconnect policy to sessions which were connected before suspend.
A wake reconnect uses the normal host verification rules with first-use and changed-key prompts disabled.
Existing authorization for routed sessions, keyboard-interactive authentication, and agent signing remains attempt-scoped.
Automatically resumed shell sessions obtain their own new transport.

`APP_EVENT_USER_SESSION` is a candidate for replacing polling in the vault's Windows lock monitor after matching lock and session-change behavior has been verified.
Screen sleep and foreground, hidden, or reopened events describe different operations and should not initiate SSH disconnect or reconnect.
The Windows runtime does not advertise those events or the OS About, Preferences, and Quit handlers.
Platforms that expose those handlers could route them through the existing application actions and orderly shutdown.
Although the Windows runtime advertises sudden termination, allow the application shutdown coordinator to finish the transport, SFTP, and settings cleanup.
External browsing already uses `Desktop` where available.
OS file, URI, print, mail, and trash handlers require a separate user workflow to define their behavior.

## References

- [Java 25 focus requests](https://docs.oracle.com/en/java/javase/25/docs/api/java.desktop/java/awt/Component.html#requestFocusInWindow()).
- [PuTTY configuration categories](https://the.earth.li/~sgtatham/putty/0.85/htmldoc/Chapter4.html).
- [KiTTY session launch and display features](https://github.com/cyd01/KiTTY/wiki).
- [IntelliJ IDEA tool windows](https://www.jetbrains.com/help/idea/tool-windows.html).
