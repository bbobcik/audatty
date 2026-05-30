---
name: discover-dev-env
description: 'Discover, maintain, and reuse machine-specific development environment knowledge for this repository. Use when tasks involve shell commands, build/test execution, external tools, shell-specific quirks, or recurring local command wrappers.'
compatibility: 'Designed for repository-local, machine-bound environment discovery on developer workstations. Findings should be stored under <PROJECT_ROOT>/.machine_env/ and reused by later tasks.'
---

# Discover and maintain the machine-local development environment

Map the locally available development capabilities before spending time on trial-and-error with external commands.

The goal of this skill is to make later tasks faster, safer, and more predictable by recording verified local facts and,
where justified, exposing a small set of shell-specific command adapters.

All local outputs of this skill live under:

- `<PROJECT_ROOT>/.machine_env/`

That directory is machine-bound, excluded from version control, and may contain multiple files with different roles.

## Primary intent

This skill exists to reduce repeated rediscovery of local execution quirks.

It should help the agent:

- understand how commands should really be invoked on this machine
- remember repository-specific setup steps
- preserve newly resolved local quirks for future tasks
- optionally maintain a small shell-native execution adapter for repeated local command patterns

Prefer verified local facts over assumptions.
Prefer one focused discovery pass and reusable machine-local notes over repeated command experiments in future tasks.

## Multi-shell awareness

The local development environment may switch between multiple shell families, for example:

- Linux bash
- Windows Git Bash
- Windows cmd
- Windows PowerShell
- Windows WSL2 subsystem

This matters because command invocation may differ in:

- quoting
- path syntax
- environment variable syntax
- setup script loading
- wrapper script choice
- error propagation
- executable resolution
- line continuation and command composition

Always verify which shell the current task is actually operating in.
Do not assume that a command pattern verified in one shell also works in the others.

Prefer shell-specific notes and shell-specific command adapters.
Treat Git Bash as bash-like, but not automatically identical to Linux bash.

## Directory model

Do not use one large monolithic environment note.

Instead, maintain a small linked knowledge tree under `.machine_env/` so that normal tasks consume only lightweight
context, while deeper introspection is available only when needed.

Recommended structure:

- `.machine_env/INDEX.md`
    - lightweight entrypoint
    - summary of the machine-local environment
    - current shell family
    - links to shell-specific notes and command adapters
    - high-value command patterns and warnings

- `.machine_env/shells/`
    - shell-specific notes, for example:
        - `linux-bash.md`
        - `windows-git-bash.md`
        - `windows-cmd.md`
        - `windows-powershell.md`

- `.machine_env/commands/`
    - shell-specific command adapters, for example:
        - `bash.sh`
        - `cmd.cmd`
        - `powershell.ps1`
    - optionally `common.md` describing their logical command vocabulary

- `.machine_env/toolchains.md`
    - available runtimes and tools
    - preferred invocation patterns
    - shell-sensitive caveats when relevant

- `.machine_env/repo-workflows.md`
    - verified repository-specific build, test, package, and task-listing workflows

- `.machine_env/setup.md`
    - repository-local environment bootstrapping steps
    - setup script sourcing/calling rules by shell

- `.machine_env/quirks.md`
    - newly discovered idiosyncrasies and their verified resolutions

- `.machine_env/introspection/*.md`
    - deeper, less frequently needed system introspection notes
    - only read when the current task truly requires them

This is a recommended structure, not a rigid requirement.
Keep the directory cohesive and easy to navigate.

## Roles of the files

### `INDEX.md`

`INDEX.md` is the primary entrypoint.

It should stay short and contain:

- environment summary
- detected or current shell family
- links to more detailed files
- the most frequently reused command patterns
- warnings about important machine-specific pitfalls
- a short note about the existence of shell-specific command adapters

Normal tasks should read `INDEX.md` first and only descend into linked files when needed.

### `shells/*.md`

Each shell-specific note should record:

- how the shell is identified
- path and quoting rules that matter in this repository
- how setup scripts are invoked in that shell
- which build/test wrappers work in that shell
- any important differences from other supported shells
- concise verified examples

Prefer separate shell notes over mixing all shell differences into one file.

### `.machine_env/commands/`

Do not assume a single shell script can serve all environments.

When the developer switches between different machine and shell environments, prefer shell-specific command adapters
under `.machine_env/commands/`.

Typical adapters may include:

- `bash.sh` for Linux bash and possibly Git Bash when the verified command patterns are compatible
- `cmd.cmd` for Windows cmd
- `powershell.ps1` for Windows PowerShell

If Git Bash behavior differs materially from Linux bash, document that in `.machine_env/shells/windows-git-bash.md` and
either:

- keep one shared `bash.sh` with caveat notes, or
- split into separate adapters if the wrapper behavior meaningfully diverges

Each adapter should remain thin, explicit, and shell-native.
Do not force one shell's semantics onto another.

### Detailed Markdown files

Detailed files should hold verified, human-readable knowledge that explains:

- what was verified
- how it should be invoked
- when the finding matters
- caveats and non-obvious behavior
- links to related files

Keep deeper introspection separate so normal tasks do not need to load it.

## Scope

This skill covers these areas:

1. **Shell and command invocation discovery**
    - identifying the active shell used by the agent
    - checking quoting, path, and script invocation conventions
    - identifying whether commands should use wrappers such as `./gradlew`, `./gradlew.bat`, `bash`, `source`, `call`,
      dot-sourcing, or equivalent local adapters

2. **Build and test workflow discovery**
    - determining the repository-root command patterns that actually work here
    - recording verified build, test, packaging, and task-listing workflows
    - capturing platform-specific and shell-specific differences that affect those workflows

3. **Toolchain and auxiliary program discovery**
    - checking whether important tools are available locally
    - recording preferred invocation patterns
    - noting missing tools only when the absence matters for developer tasks

4. **Repository-local environment setup discovery**
    - identifying setup scripts and environment-loading patterns
    - recording whether they must be sourced, dot-sourced, called, or executed
    - identifying project-local variables, profiles, or wrappers that affect workflows

5. **Machine-local helper maintenance**
    - writing and updating `.machine_env/commands/*`
    - exposing thin wrappers for repeatedly painful local command patterns
    - adding self-check and capability helpers where justified

6. **Local knowledge maintenance**
    - writing concise verified findings into `.machine_env/*.md`
    - updating files when a new quirk is resolved later
    - keeping the knowledge tree factual, safe, and easy to scan

## When to use this skill

Use this skill when a task:

- will execute external commands
- depends on local tool availability or shell behavior
- has already hit machine-specific or shell-specific trial-and-error
- needs to understand how builds, tests, or scripts are normally invoked here
- introduces a newly discovered local workaround that should be remembered
- repeatedly needs some shell action that would benefit from a thin stable adapter

Do not use this skill for pure code-only tasks that do not depend on the local execution environment.

## Discovery and maintenance workflow

Follow this order and keep the pass focused.

### 1. Check whether `.machine_env/INDEX.md` already exists

- If it exists, read it first.
- Reuse still-relevant findings instead of rediscovering them.
- Identify the current shell family.
- Follow links only to the files relevant to the current task and shell.
- Verify only the parts that matter for the current task.
- If a finding is stale or contradicted by current evidence, update it.

### 2. Inspect repository-provided evidence before probing the machine

Check repository files that already document or imply local workflows, such as:

- `AGENTS.md`
- `.github/copilot-instructions.md`
- project README files
- setup scripts
- build scripts and module build files
- project-local helper scripts

Use these files to form a small hypothesis before invoking commands.

### 3. Verify only the capabilities needed for the task

Typical discovery topics:

- current shell family and path semantics
- repository-root build command wrapper for that shell
- test command wrapper for that shell
- available runtime and tooling
- setup script invocation pattern
- auxiliary tools relevant to the task

Do not inventory the whole machine if the current task only needs one or two capabilities.

### 4. Record verified findings into the appropriate `.machine_env/*.md` file

Write down:

- what was verified
- in which shell it was verified
- how it should be invoked here
- any important caveat or quirk
- when the finding matters

Prefer concise facts over raw terminal transcripts.

Update `INDEX.md` only with the summary and links.
Put deeper detail into the most appropriate linked file.

### 5. Maintain shell-specific command adapters only when justified

Add or update a command adapter only when:

- the command pattern is repeatedly useful
- the adapter hides a real machine-specific or shell-specific quirk
- the adapter improves reliability or consistency
- the adapter remains thin and understandable

Do not add adapters for one-off tasks or speculative future needs.

### 6. Append newly resolved idiosyncrasies later

If a future task reveals a new local or shell-specific quirk and the issue gets resolved, record that resolution in
`.machine_env/quirks.md` or a more specific file so later tasks do not repeat the same discovery work.

Treat the directory as a living local knowledge base, not as a one-time setup note.

## How to use linked discovery

Prefer gradual discovery.

- Start from `.machine_env/INDEX.md`
- Determine the relevant shell family
- Load only the linked files needed for the current task
- Load `.machine_env/introspection/*.md` only when deeper system inspection is required

Examples:

- For a normal Gradle test task in bash, read `INDEX.md`, then the relevant shell note, then `repo-workflows.md` or
  `setup.md` if needed.
- For diagnosing shell quoting or sourcing issues, read the relevant file under `shells/`.
- For missing tools or runtime questions, read `toolchains.md`.
- For deeper system behavior or unusual failures, descend into `introspection/*.md`.

Do not pull full-system introspection into routine tasks unless the task truly needs it.

## Bootstrap and growth policy

Do not create the full `.machine_env/` tree too eagerly.

Start with moderate size and grow only when the current task justifies additional files.

### Minimum bootstrap on a new machine or repository

Create only these files first:

- `.machine_env/INDEX.md`
- one shell note for the active shell under `.machine_env/shells/`
- `.machine_env/repo-workflows.md`
- `.machine_env/quirks.md`

This is the minimum useful structure.

### Add more files when needed

Create these only after the task demonstrates real need:

- `.machine_env/toolchains.md`
    - when tool availability or invocation patterns materially affect work
- `.machine_env/setup.md`
    - when repository-local setup is required or non-obvious
- `.machine_env/commands/common.md`
    - when shell-specific adapters are being introduced and need a shared conceptual vocabulary
- `.machine_env/commands/*`
    - only when repeated shell actions justify thin wrappers
- `.machine_env/introspection/*.md`
    - only when deeper machine inspection is required

### Growth rules

- Prefer adding one focused file over expanding `INDEX.md` into a large note.
- Do not create shell notes for shells that are not relevant on the current machine.
- Do not create command adapters before a real command pattern has been verified.
- Do not add files “just in case”.
- Keep the knowledge tree proportional to actual task complexity.

### Adapter bootstrap rules

When creating shell-specific adapters:

- start from minimal skeletons
- keep setup/build/test/package hooks as placeholders until verified
- only replace placeholders after the real command pattern has been confirmed in that shell
- keep wrappers close to the repository’s actual verified commands
- avoid speculative abstraction

### File creation priority

When a task needs more structure, prefer this order:

1. update `INDEX.md`
2. add or update the relevant shell note
3. add or update `repo-workflows.md`
4. add or update `quirks.md`
5. add `setup.md` if setup is needed
6. add `toolchains.md` if tool availability matters
7. add `commands/common.md` if adapters are introduced
8. add shell-specific command adapters
9. add introspection files only for deeper diagnostics

## Guidance for shell-specific command adapters

### Allowed contents

Shell-specific command adapters may contain:

- thin wrappers around verified local command patterns
- safe environment exports or shell-native variable setup
- setup helpers that load known local scripts correctly
- capability predicates
- self-check helpers
- small path normalization helpers if genuinely needed

### Preferred logical operations

Where practical, keep the logical vocabulary aligned across adapters.

Examples of logical operations:

- repo root resolution
- project environment setup
- build
- test
- package
- self-checks
- capability checks

Implement them in shell-native syntax appropriate for each adapter.

### Preferred function or command shapes

Good examples include logical helpers such as:

- repo root resolution
- environment setup
- build wrapper
- test wrapper
- runtime presence check
- `check_all`
- capability predicates such as whether Docker or Java is present

Use shell-native implementations and naming conventions appropriate for the shell.

### Disallowed or discouraged contents

Do not put these into `.machine_env/commands/*`:

- secrets, tokens, passwords, API keys, keystore passwords, or private credentials
- large orchestration flows
- destructive commands with ambiguous names
- repository business logic
- project automation that belongs in checked-in scripts
- adapters that silently suppress errors
- adapters that perform many hidden side effects

### Behavioral rules for adapters

Shell adapters should:

- be explicit
- fail loudly
- keep stderr visible
- avoid surprising hidden state changes
- avoid doing much more than the name suggests
- echo or document effective behavior when useful
- remain obviously machine-local and testable

Keep them:

- thin
- explicit
- low in side effects
- easy to inspect
- consistent in intent across shells

Do not create a large cross-shell abstraction layer unless repeated use clearly justifies it.

## Recommended helper categories

When useful, prefer these categories of shell helpers:

### 1. Command wrappers

Examples:

- verified build wrapper
- verified test wrapper
- verified packaging wrapper

### 2. Setup helpers

Examples:

- sourcing, dot-sourcing, or calling a repository-local setup script correctly
- activating a local profile or environment when needed

### 3. Capability predicates

Examples:

- whether Java exists
- whether Docker exists and what context it should use
- whether repository environment initialization is needed

### 4. Self-check helpers

Examples:

- verify shell assumptions
- verify runtime assumptions
- verify preferred wrapper commands still work

These helpers reduce rediscovery and make environment knowledge easier to revalidate.

## What to verify first in a new repository

Start with the most common workflow questions:

1. Which shell is the agent actually using?
2. Which build/test wrapper should be used from that shell?
3. Are there repository setup scripts that must be sourced, called, or dot-sourced?
4. Which repository-root commands are the normal starting points for:
    - listing tasks
    - building
    - testing
    - packaging
5. Which auxiliary tools are available when needed later?
6. Would any repeated shell action benefit from a thin adapter under `.machine_env/commands/`?

Still verify the current machine before recording findings as local fact.

## Writing rules for Markdown files under `.machine_env/`

- Record only verified facts or clearly labeled observations.
- Prefer short bullet points over long narrative logs.
- Record command patterns, not huge terminal dumps.
- Note whether a finding is machine-specific, shell-specific, or task-specific.
- Update notes when a later task proves a better invocation pattern.
- Keep older entries if they still explain why a non-obvious workaround exists.
- Keep `INDEX.md` short and route to details instead of duplicating them.

## Asset templates

Use repository-provided asset templates when creating new machine-local files.

Recommended asset mapping:

- `assets/INDEX.md`
    - template for `.machine_env/INDEX.md`
- `assets/shell-template.md`
    - template for a new shell note under `.machine_env/shells/`
- `assets/repo-workflows.md`
    - template for `.machine_env/repo-workflows.md`
- `assets/quirks.md`
    - template for `.machine_env/quirks.md`
- `assets/toolchains.md`
    - template for `.machine_env/toolchains.md`
- `assets/setup.md`
    - template for `.machine_env/setup.md`
- `assets/introspection-template.md`
    - template for a new `.machine_env/introspection/*.md` note
- `assets/commands/common.md`
    - template for `.machine_env/commands/common.md`
- `assets/commands/bash.sh`
    - skeleton for `.machine_env/commands/bash.sh`
- `assets/commands/cmd.cmd`
    - skeleton for `.machine_env/commands/cmd.cmd`
- `assets/commands/powershell.ps1`
    - skeleton for `.machine_env/commands/powershell.ps1`

### Asset usage rules

- Prefer copying from assets rather than inventing ad hoc file structure.
- Use only the assets relevant to the current task and active shell.
- Do not instantiate all assets at once.
- After creating a file from an asset, trim unused sections rather than filling everything with placeholders.
- Keep generated files factual and machine-local.

## Safety constraints

- Do not store secrets, tokens, passwords, API keys, private certificates, or private keystore details anywhere under
  `.machine_env/`.
- Do not store sensitive local-only values unless they are necessary and safe.
- Prefer recording tool presence, versions, invocation patterns, and adapter behavior rather than personal machine
  details.
- Do not assume that one developer machine matches another; record facts for the current machine and shell only.
- Treat `.machine_env/` as machine-bound and non-versioned.

## Recommended `.gitignore` usage

The repository should ignore the whole machine-local directory with one short rule:

- `.machine_env/`

This keeps all machine-bound knowledge and helper artifacts outside version control.

## Expected outcome

After using this skill:

- the repository has a machine-local knowledge tree under `.machine_env/`
- `INDEX.md` provides a compact entrypoint for routine tasks
- deeper introspection is separated from normal task context
- shell-specific notes document the supported environments
- shell-specific command adapters provide thin reliable local wrappers
- common build and test commands are known up front for the active shell
- recurring shell quirks can be handled through small stable native adapters
- future tasks spend less time on shell/tool rediscovery
- newly resolved local quirks are preserved for later reuse
- command execution becomes more deterministic and less trial-and-error

## References

Suggested machine-local files:

- `.machine_env/INDEX.md`
- `.machine_env/shells/linux-bash.md`
- `.machine_env/shells/windows-git-bash.md`
- `.machine_env/shells/windows-cmd.md`
- `.machine_env/shells/windows-powershell.md`
- `.machine_env/commands/bash.sh`
- `.machine_env/commands/cmd.cmd`
- `.machine_env/commands/powershell.ps1`
- `.machine_env/commands/common.md`
- `.machine_env/toolchains.md`
- `.machine_env/repo-workflows.md`
- `.machine_env/setup.md`
- `.machine_env/quirks.md`
- `.machine_env/introspection/*.md`

Suggested asset templates:

- `assets/INDEX.md`
- `assets/shell-template.md`
- `assets/repo-workflows.md`
- `assets/quirks.md`
- `assets/toolchains.md`
- `assets/setup.md`
- `assets/introspection-template.md`
- `assets/commands/common.md`
- `assets/commands/bash.sh`
- `assets/commands/cmd.cmd`
- `assets/commands/powershell.ps1`