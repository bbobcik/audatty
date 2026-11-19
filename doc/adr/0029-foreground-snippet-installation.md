# ADR 0029 Foreground snippet installation

## Decision

The operator starts one prepared selection at the intended shell prompt and confirms changes in that same foreground process.
Audatty offers a reviewed launch command and a local script file containing the same selection.
A shell can retain the complete launch command, including recoverable variable values, in its history.
The script file is for operator-managed delivery and removal.
Changing the selection or a destination requires a newly prepared run.
The GUI observes progress and sends no input to an installer in response to a report.

## Evidence

An interactive Bash PTY fixture granted credit to one reader, queued eight inert bytes, and killed its foreground process group.
Readline subsequently held all eight bytes as an unsubmitted command.
Delaying delivery until the process group exited gave the same result.
A normal run delivered the marker to its intended reader and left an empty shell draft.
The tests observed the draft without executing it.
A private socket stayed bound to its original peer in the same schedules, but establishing a route to that peer inside arbitrary nested sessions would impose a new connection requirement.

## OSC observations

The selector is 8248 and the common fields are shown below.

```text
8248;audatty-install;1;RUN;REVISION;SEQUENCE;ITEM;KIND[;FIELDS…]
```

RUN is a client-generated 32-digit lowercase hexadecimal token unique to the prepared selection.
Revision and sequence are positive decimals, and item zero denotes the whole batch.
A fresh run starts with revision and sequence one.
Text fields are nonempty hexadecimal UTF-8 bytes without control or formatting characters.
Both BEL and ST terminate an observation.
The parser consumes malformed private reports and routes recognized reports directly to an installation listener.
Only a matching run and ordered sequence on the originating SSH attempt can update its preview.

| Kind | Additional fields |
| --- | --- |
| ready | Effective user, host, home and shell as text |
| effect | Item-local effect ID, action, path and summary as text |
| inspected | None |
| applying | None |
| effect-result | Effect ID and installed, current or skipped |
| result | installed, current, skipped or partial |
| failure | Allowlisted recovery reason |
| cancelled, end | None |

Actions are create, replace, current, mkdir, link or blocked.
Review is limited to 256 effects and 1 MiB of decoded effect metadata.
Exact file content comes from the captured local selection.
Terminal reports carry observations only and grant no authority to write files or terminal input.
