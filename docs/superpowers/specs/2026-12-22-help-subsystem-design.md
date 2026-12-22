# Audatty Help Subsystem Design

Status is approved for delivery by phase.
Phase 0 is complete, and [ADR 0030](../../../doc/adr/0030-baked-help-content.md) records its result.

## Goal

Every screen, feature and operating procedure in Audatty has a help topic that is accurate, reachable from where the user is, and kept accurate by the build.

The original plan had three parts, namely architecture, topic catalog and content.
This version keeps them and adds the parts that decide whether the help stays useful.

| Original | Amendment |
|---|---|
| Rich text and SVG | Markdown and SVG sources baked into HTML and bitmaps during the build, with a proof of the result before anything depends on it |
| Topic catalog | Stable topic ids bound to menu actions, settings pages and dialogs, with a test that fails on an undocumented surface |
| Writing content | Topic templates, one pilot topic of each type first, then waves ordered by user need, each checked against the running code |
| Not covered | Context help, search, links from error messages, drift control, offline and security rules, accessibility, ownership after release |

## Findings that shape the design

- The Help menu has only Keyboard Shortcuts, Application Log and About.
- User documentation currently lives in `README.md`, which mixes it with build instructions, and in `doc/configuration/options.md`, which mixes it with JSON details.
- Hand-written UI paths have already drifted.
  The README places Connection Probes and Canary Probes under `Connection`, but the menu has them under `Tools`.
  It also sends readers to a saved server's `Main` tab, which is now titled `Connection`.
- Settings pages for profiles and groups already have stable ids such as `server.timeout`.
  Menu actions mostly do not, and some change their label at run time, for example `Disconnect <session>`.
- The app has no Markdown or SVG library.
- Three of the five diagrams in `doc/tty/diagrams` use `foreignObject`, which Java SVG renderers generally do not draw.
- CI builds on Windows and Linux, so baking cannot depend on fonts or tools installed on one machine.
- The About dialog lists license names from a table written in Java, without license texts.
  Several shipped libraries, such as Logback, MigLayout and picocli, have no license file in their JAR.
- A focused terminal sends F1 to the server, where programs such as `htop` use it.
- Many dialogs are modal, so an ordinary help window would be blocked exactly when it is needed.
  `McpApprovalAttention` already solves this with `APPLICATION_EXCLUDE`.

## Architecture

### Placement

| Part | Location | Shipped |
|---|---|---|
| Sources, namely the catalog, Markdown, SVG and screenshots | `app/src/main/help/en/` | No |
| Font for text in diagrams | `app/src/main/help/fonts/` | No |
| Baker | `helpBaker` source set in `app` | No |
| Baked output | `app/build/generated/help`, added to the application resources | Yes |
| Catalog, topic loading and search, without Swing types | `app.help` | Yes |
| Window and context lookup | `app.gui.help` | Yes |

- A source set gives the baker its own dependencies without adding a Gradle project.
- Add an `internalDeny` rule that keeps `app.help` independent of `app.gui`.
- Baked files are build output and are not committed.

### Sources

- `catalog.json` holds the tree, order, ids, titles, types, keywords and bound surfaces.
- Each topic is one Markdown file named after its id.
- Diagrams and annotated screenshots are SVG files under `img/`.
  Draw them directly, because Mermaid exports depend on a style sheet that the baker rejects.
- Screenshots are PNG files under `img/screens/`, committed as captured.

### Baking

The `bakeHelp` task runs before `processResources`, is cacheable, and works with the configuration cache.

1. Validate the catalog, topic structure, links and images, and fail with the file and line of the problem.
2. Convert each topic to the small HTML subset that `JEditorPane` displays well.
3. Convert each SVG to PNG and write its size and title into the image tag as `width`, `height` and `alt`.
4. Scale each committed screenshot to the display sizes and write the same image tag attributes.
5. Write one index with the tree, titles, keywords, headings, plain text and surface bindings.

The baker uses `commonmark` with its tables extension, `jsvg` and Jackson.
Only Jackson is also used at run time, so the application gains no library and no license entry.
The new build dependencies still need entries in `libs.versions.toml` and the checksum file.

### Diagrams as bitmaps

- Bake each diagram at 100%, 125%, 150% and 200%, and load the set as one multi-resolution image.
  Swing then draws exact pixels at the common Windows scales instead of resampling small labels.
- Author diagrams at widths and heights divisible by four, so that every size is a whole number of pixels.
- Limit diagrams to the topic column width, because they do not grow with the text size setting.
- Draw diagram text only with a font file supplied to the baker, and reject any other font family.
  This keeps Windows and Linux builds alike.
- Bake one light palette with its own background, matching the application's light theme.
  A dark application theme would need a second baked set.
- Repeat essential information in the topic text, because text inside a bitmap cannot be selected, searched or read aloud.

### Screenshots

Screenshots are captured once by hand and committed.
The build does not recreate them, and an outdated screenshot is an accepted risk that never fails the build.

- Lay the screen out and capture it at 200% scale with the light theme, and let the baker derive the 100%, 125% and 150% sizes.
- Use a fresh profile with synthetic names, hosts and terminal text, and check every image for private data before committing it.
- Crop to the window or area that the topic describes.
  An image wider than the topic column is shown reduced, and a click opens it at full size.
- Record the alternative text and the application version in `catalog.json`, so that old captures are easy to find when someone wants to refresh them.
- Write the topic so that it can be followed without the screenshot, which limits the harm when one becomes outdated.
- Use screenshots mainly for Screen topics and the first steps, and omit them for short confirmations.
- Capture on an isolated display after the described screens have settled, in one session for each content phase.

### Annotated screenshots

An SVG file can place a screenshot and draw callouts, highlights or arrows over it.
The baker flattens both into one bitmap, so the application treats it like any other image.
A screenshot without annotations is used directly as a PNG.

- The SVG refers to the PNG by a relative path instead of embedding its data.
  The capture can then be replaced on its own, and changes to the overlay stay readable in review.
- The SVG uses the logical size of the capture, which is half its pixel size, so that overlay positions match the screen at 100%.
- Mark controls with numbered callouts, and explain each number in a list in the topic text.
- Use one shared style for callouts, highlights and arrows in all topics.
- Check the callout positions whenever the PNG is replaced, because the build cannot detect that a control has moved.
- Never cover private data with an overlay, because the committed PNG still contains it.

### Values resolved at run time

Menu paths and shortcuts are known only to the running application, so the baker keeps those placeholders in its output.
The loader replaces them when a topic opens, and escapes the inserted labels.

| Source | Resolved | Result |
|---|---|---|
| `{topic:trust.host-keys}` | While baking | A link with the target's title |
| `{licenses}` | While baking | The third-party license table, used only by `ref.licenses` |
| `{menu:session.capture}` | At run time | The current menu path, such as Session → Capture Terminal… |
| `{key:session.sftp}` | At run time | The current shortcut |
| `{shortcuts}` | At run time | The complete shortcut table, used only by `start.shortcuts` |

### Third-party licenses

- `licenses.json` replaces the table in `AboutPanel` and lists each component with its artifacts, license, copyright notice and license text.
- License texts are stored under `licenses/` beside the help sources, and each distinct text is baked once as a page linked from the topic.
- The list covers libraries, the bundled DejaVu fonts, and the Java runtime included in the Windows application image.
- The About dialog reads the same baked list and links to the topic, so the two cannot disagree.
- Take each license and notice from the shipped version of the component, and review them before release.

### Alternatives considered

| Option | Assessment |
|---|---|
| **Baked HTML and PNG in `JEditorPane`** | Recommended. No new runtime library, errors appear in the build, and topics open quickly. |
| Convert Markdown and SVG at run time | Scales freely, but ships two or three libraries and finds content errors later. |
| JavaFX WebView | Complete HTML and SVG, but adds a browser engine and native libraries per platform. |
| System browser | Little code, but loses context help and live menu and shortcut values. |

### Safety

- The baker rejects raw HTML in topics, because Swing's HTML support can instantiate classes named in `<object>` tags.
- Images load only from bundled help resources, and the help makes no network request.
- The baker accepts external links only to allowlisted HTTPS sites, and they open in the browser after a click.
- Help never shows session data, host names, credentials or terminal text.
- Search queries are not logged.
- A missing topic or image shows a plain message with a link to Contents, and logs the topic id with a reason code.

### Help window

- One reusable, modeless window with contents and search on the left and the topic on the right.
- Back, Forward, Contents, text size, find in topic, and copy.
- Previous Topic and Next Topic (Ctrl+Left, Ctrl+Right) below the page follow the order of the contents.
  Text fields keep these keys for moving by words.
- It is excluded from application modality, so it works while a modal dialog is open.
- Opening it never changes, submits or dismisses the dialog underneath.
- It remembers its size and position through the existing window placement support.
- Keyboard use is complete, and links, headings and diagrams have accessible names.

### Reaching a topic

- **Help → Audatty Help** opens Contents.
- **F1** opens the topic for the focused control, then its page, dialog or window, then Contents.
- **Ctrl+Shift+H** does the same everywhere, including from a focused terminal.
  The terminal already leaves Ctrl+Shift+letter to the application.
- F1 in a focused terminal continues to go to the server.
- Settings pages and larger dialogs show a small Help button.
  Short confirmations do not.
- Error messages with a documented recovery offer **Help** beside their existing text.
  The guidance in the message must remain sufficient on its own.
- Omni-command gains a `?` prefix for searching help.

Search uses the baked index of titles, keywords, headings and text, ranked in that order.
Keywords include terms users bring from other clients, such as "PuTTY session", "known_hosts" and "jump host".

## Topic model

| Type | Answers | Fixed structure |
|---|---|---|
| Concept | What is this and when do I need it | Summary, why it matters with typical cases, explanation, usually a diagram, related topics |
| Task | How do I do it | Purpose, when to use it (the problem and typical cases), before you start, numbered steps, result, if it fails |
| Screen | What does this window or page do | Purpose, how to open it, each control, defaults and limits, related tasks |
| Troubleshooting | Why did it fail | Exact message, likely causes, checks in order, when to contact the administrator |

Each topic covers one question.
A screen with one purpose can share its topic with the task it performs.

## Initial catalog

Topics marked ◆ carry a diagram.

**1. Getting started**

- `start.welcome` Audatty at a glance ◆
- `start.first-connection` Make your first connection
- `start.shortcuts` Keyboard shortcuts, generated from the live menus

**2. Connections**

- `conn.tree` Connection tree and groups
- `conn.profile` Create and edit a profile
- `conn.inheritance` How settings are inherited ◆
- `conn.find` Find saved connections, views and facets
- `conn.tags` Tags and tag relationships
- `conn.environment` Mark production and other environments
- `conn.openssh` OpenSSH profiles and local overlays
- `conn.file-inventory` File inventory
- `conn.routes` Connect through reviewed SSH routes ◆

**3. Sign-in and trust**

- `trust.host-keys` Host keys, first trust and changed keys ◆
- `trust.authentication` Authentication methods
- `trust.key-enrollment` Enroll an SSH key
- `trust.sensitive-text` Sensitive text and the vault
- `trust.credential-migration` Migrate saved credentials
- `trust.desktop-sudo` Desktop sudo

**4. Sessions and windows**

- `session.lifecycle` Connect, disconnect, reconnect and close ◆
- `session.windows` Session Overview, separate windows, Compact Mode and full screen
- `session.workspaces` Save and open workspaces
- `session.omni` Omni-command
- `session.search` Find in one terminal or across sessions
- `session.notifications` Notify Me and notification policy
- `session.keepalive` Keepalive, anti-idle and shell timeout
- `session.inspector` Session Inspector
- `session.settings` Session Settings

**5. Terminal**

- `term.selection` Select and copy
- `term.capture` Capture Terminal
- `term.paste` Paste and paste review
- `term.keys` Special keys and Hold Shell
- `term.history` Command History and shell integration
- `term.appearance` Fonts, colors and per-display appearance
- `term.presentation` Presentation Mode

**6. Input and automation**

- `input.editor` Command Editor
- `input.sequences` Input Sequences
- `input.snippets` Target server snippets
- `input.install` Install snippets on a server ◆
- `input.variables` Snippet variables

**7. Files and tunnels**

- `files.browse` Browse with SFTP
- `files.copy` Copy files and resolve conflicts
- `files.manage` Rename, move, delete and view remote files
- `net.forwarding` Local, remote and dynamic forwarding ◆
- `net.named` Named Tunnels
- `net.overview` Tunnel Overview

**8. Probes**

- `probe.connection` Connection Probes
- `probe.canary` Canary Probes ◆

**9. AI access**

- `ai.overview` What an AI client can see and do ◆
- `ai.enable` Turn on AI access and authorize a client
- `ai.control` Approve, watch and stop AI control
- `ai.status` AI Access Status and reset

**10. Settings**

- `settings.appearance` Appearance
- `settings.terminal` Terminal
- `settings.notifications` Notifications
- `settings.workspace` Workspace
- `settings.system` System
- `settings.presentation` Presentation
- `settings.ai-access` AI Access
- `settings.sequences` Input Sequences
- `settings.variables` Snippet Variables
- `settings.profile` Profile and group settings, with a section for each category and links to the related tasks

**11. Troubleshooting**

- `trouble.network` The server cannot be reached
- `trouble.authentication` Sign-in fails
- `trouble.host-key` The host key is rejected or cannot be checked
- `trouble.forwarding` A tunnel does not start
- `trouble.sftp` A transfer fails or is incomplete
- `trouble.startup` Audatty does not start or the profile is in use
- `trouble.log` Use the Application Log
- `trouble.live` Use Live Communication
- `trouble.evidence` Export incident evidence

**12. Reference**

- `ref.command-line` Command-line options and links
- `ref.storage` What Audatty stores and where
- `ref.terminal` Terminal compatibility
- `ref.snippets` Built-in snippets
- `ref.snippet-variables` Snippet variable reference
- `ref.licenses` Third-party licenses, generated from the license list

The developer simulator and the development session dialog are exempt.
Roadmap features that are not in the application are not described.

## Keeping it complete and correct

Checks on the sources run while baking, so a content error stops the build.

- **Links.** Every topic and image link resolves, external links match the allowlist without a network check, and every catalog entry has a file and the reverse.
- **Structure.** Each topic has the sections its type requires.
- **SVG.** Files contain no `foreignObject`, script, style sheet, embedded image data or external reference, and each has a title, valid dimensions and the supplied font.
  The only images they can refer to are PNG files under `img/screens/`.
- **Licenses.** Every third-party artifact on the runtime classpath has an entry in `licenses.json` with a license text, and no entry names an artifact that is no longer shipped.
- **Screenshots.** Each file is a readable PNG with alternative text and a recorded version, and is used by a topic directly or through an SVG.
  Its content and age are not checked.

Checks against the application run headlessly in `:app:test`.

- **Coverage.** Every menu action, settings page and dialog class maps to a topic or to an exemption with a reason.
  Adding a screen without either fails the build.
- **Placeholders.** Every menu and shortcut placeholder names an existing action.
- **Display.** Every baked topic loads at the minimum window width without a missing image or horizontal overflow.

Tests cannot establish that a statement is true.
Each topic is therefore checked against the current implementation and its ADR before it is accepted, and security topics get a separate review.
`AGENTS.md` gains the rule that a change in user-visible behavior updates its topic in the same commit.

## Writing rules

- Write for someone who knows SSH basics and has not used Audatty.
- Use the exact labels shown in the UI, through references where one exists.
- Give one action per numbered step and state the visible result.
- State defaults, limits and irreversible effects where the user makes the decision.
- Never suggest bypassing host-key verification, paste review or an approval.
- Use a diagram only where relationships or order matter.
- Use a screenshot to help the reader recognize a screen, and keep labels, values and steps in the text.
- Write in English, like the UI, with the `en` folder leaving room for translations.

## Delivery

Each phase ends with its gate.

| Phase | Work | Gate |
|---|---|---|
| 0. Prove | ADR 0030 and a minimal `bakeHelp` for one topic with a table, a diagram and an annotated screenshot | Diagram and screenshot labels readable at 100%, 125%, 150% and 200%, the same layout from Windows and Linux builds, second build taken from cache, app image contains the baked files and no new library |
| 1. Core | The rest of the baker, namely topic links, license table, direct screenshots, reduced wide images, external link allowlist, structure and screenshot checks, then the loader, window, search, Help menu, and one pilot topic of each type | The owner approves the look, the structure and the tone, and text spacing is correct in a window on scaled displays |
| 2. Context | Action ids, F1 and Ctrl+Shift+H, Help buttons, coverage test with unwritten topics listed as pending | Help opens the right topic from a modal dialog and from the terminal |
| 3. Core content | Sections 1 to 5 and 11, with their screenshots | No pending entries in those sections, security review done, screenshots checked for private data |
| 4. Remaining content | Sections 6 to 10 and 12, with their screenshots | Pending list empty, screenshots checked for private data, and the test then rejects new pending entries |
| 5. Integration | Help on error messages, Omni-command `?`, user guidance moved out of the README | README covers overview, build and development, and links to the help |
| 6. Acceptance | One desktop pass over keyboard use, scaling, modal dialogs and a sample of procedures followed literally | Findings fixed |

All phases are complete, and the owner approved phase 1.
The coverage test has no pending list: it rejects a surface, menu command or window that has neither a topic nor an exemption.
Four acceptance classes that need the real desktop, the clipboard or a packaged version were not run with phases 2 to 6.
The phase 6 pass ran on a separate Windows desktop at 100%, 125%, 150% and 200%, and no run on the owner's desktop was used.
It checked keyboard use, Help from a modal dialog and from an error message, and nine procedures followed literally.
Its findings are fixed: wide images now shrink to the page, a small window takes space from the contents first, and steps name the exact buttons.
At 200% text in the smallest window, the wide tables in `ref.command-line`, `ref.storage` and `ref.snippet-variables` still scroll sideways, which is accepted.
The example file and its tables in `conn.file-inventory` scroll sideways there as well.

Writing in bulk starts only after phase 1, so that a change of template affects four topics and not all of them.

## Outside the first version

- Translations, automatic screenshot capture, video, guided tours and online updates.
- A web or PDF edition, although the Markdown and SVG sources allow one later.
- Offering help topics to AI clients over MCP.

## Decisions to confirm

1. Baked HTML and PNG in `JEditorPane`, with three small libraries used only by the build.
2. F1 stays with the server in a focused terminal, and Ctrl+Shift+H opens help there.
3. User guidance moves from the README into the help, so that it has one home.
4. English only in the first version.
