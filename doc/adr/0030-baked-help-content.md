# ADR 0030: Baked help content

## Status

Proposed

## Date

2026-12-22

## Context

Audatty needs offline help for its screens, features and procedures, with formatted text, diagrams and annotated screenshots.
The application has no Markdown or SVG library, and its user interface is Swing with one light theme.
Help text maintained by hand has already drifted from the menus in `README.md`.
The [design](../../docs/superpowers/specs/2026-12-22-help-subsystem-design.md) describes the topics, the help window and the delivery phases.

## Decision

Write topics in Markdown and diagrams in SVG, and convert them during the build.
The `bakeHelp` task produces HTML for `JEditorPane`, one PNG for each image at 100%, 125%, 150% and 200%, and a JSON index.
`processResources` adds the result to the application JAR, and the baked files are not committed.

Keep the baker in the `helpBaker` source set of `:app`.
Its libraries, commonmark and JSVG, stay off the application runtime classpath, so the application ships no new library.

Capture screenshots by hand and commit them as PNG files.
An SVG can link to a committed screenshot and draw callouts over it, and the baker flattens both into one image.

Load the four sizes at run time as one multi-resolution image.

Show topics in one modeless help window that modal dialogs do not block.
`app.help` loads and searches the baked content without Swing, and `app.gui.help` owns the window.
Resolve menu paths and shortcuts from the live menu bar by command id, and never show a session name in help.
Bind a topic to the application through surface ids, which are menu command ids, settings page ids and dialog marks set with `HelpSurfaces`.
An error message offers Help when a topic lists its reason as `problem.<REASON>`, or its kind of session failure as `failure.<kind>`.
Omni-command searches the topics with the `?` prefix.
F1 and Ctrl+Shift+H open the topic of the nearest marked component, and a focused terminal keeps F1 for the server.
The catalog lists each window that needs no help under `exempt` with its reason, and `HelpCoverageTest` rejects any other gap.
A page can load only images from the application, and a link can open only a topic, a baked image or an allowed `https` site.

Keep the third-party component list in `app/src/main/help/licenses.json`, which supplies both the help topic and Help → About Audatty.
The bake fails when the list and the shipped libraries differ.

Reject source content that would be drawn differently on another machine or would weaken the application.
The baker fails with the file and line for raw HTML, a missing or unreadable image, an external reference, `foreignObject`, scripts, style sheets, and any font other than the supplied DejaVu Sans.
It also fails for a link to an unknown topic or an external site that is not allowed, an unknown placeholder, a missing section for the topic type, and a topic or image that nothing uses.

## Evidence

The proof used one topic, `net.forwarding`, with a table, a diagram and an annotated screenshot of the real rule form.

- Swing chose the bitmap with the exact pixel size at each of the four scales, and the labels were readable.
- The table text could be selected, and each image carried its description.
- Builds on Windows and in a Linux container produced identical bytes for all ten files.
- An unchanged bake came from the build cache, and the task works with the configuration cache.
- The Windows app image contained the baked files and neither baker library, and its launcher smoke test passed.

The second step added the window and one topic of each type.

- The real window was opened at 100%, 125%, 150% and 200% on a separate Windows desktop, and its text was evenly spaced at each scale.
- Headings are about 3% wider at 125% and 150%, because Swing rounds letter widths to whole pixels.
- Windows and Linux builds again produced identical files, 35 in total.

## Findings

- JSVG draws a placeholder and reports nothing when it cannot load a linked image.
  The baker therefore reads every linked PNG itself before drawing.
- JSVG passes a linked image's address through its resource policy twice, and its own relative-only policy rejects the second, resolved address.
  The baker uses a policy that admits only files in the screenshot folder.
- JSVG ignores arrowheads set on a group, so set `marker-end` on each path.
- Mermaid exports depend on a style sheet, which the baker rejects, so draw help diagrams directly as SVG.
- A font loaded by path stays open on Windows until the JVM exits, so the baker loads it from a stream.
- `HTMLEditorKit` shares one style sheet across the application, so the help window supplies its own.
- A screenshot painted by scaling a layout made for 100% clips some labels.
  Lay the screen out at 200% before capturing it.

## Consequences

Content errors stop the build instead of reaching users.
Topics open without conversion, and one set of sources serves both distributions.
Images do not grow with the text size, and a dark theme would need a second baked set.
Text inside an image cannot be searched or read aloud, so the topic text must repeat what matters.
Screenshots can become outdated without failing the build, which is an accepted risk.
The repository gains two DejaVu Sans font files of about 1.4 MB in total, which are used only by the build.

## Alternatives

- Converting at run time would keep images scalable, but would ship two or three libraries and find content errors later.
- JavaFX WebView renders complete HTML and SVG, but adds a browser engine and native libraries for each platform.
- Opening the system browser needs little code, but loses context help and live menu and shortcut values.

## Validation

Run `./gradlew :app:test --tests '*help*'` for the baker, the loader and the page, and `./gradlew :support:test-utils:architectureTest` for the project boundaries.
Compare `app/build/generated/help` between a Windows and a Linux build after changing JSVG, the JDK or the font.
