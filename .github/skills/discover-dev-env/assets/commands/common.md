# Command adapter vocabulary

This file documents the intended logical vocabulary of machine-local shell-specific
command adapters under `./commands/`.

It is a conceptual contract, not a requirement that every adapter implement every command.

The purpose is to keep shell-native adapters aligned in intent where practical.

## General rules

- Adapters must remain thin, explicit, and shell-native.
- Do not force one shell's semantics onto another.
- Do not add wrappers for one-off tasks.
- Do not store secrets or sensitive values.
- Prefer commands that expose already verified local invocation patterns.
- Keep stderr visible and fail loudly.
- Avoid hidden side effects.

## Logical command categories

### 1. Repository location

Purpose:

- resolve or switch to repository root in a reliable shell-native way

Possible logical operation:

- repo root resolution

Notes:

- implement only if it materially improves reliability

### 2. Environment setup

Purpose:

- load or activate repository-local setup needed before other workflows

Possible logical operations:

- project environment setup
- setup verification

Notes:

- shell-specific loading semantics may differ
- sourcing, dot-sourcing, call, or execution may not be interchangeable

### 3. Build

Purpose:

- invoke the verified primary build workflow for the current shell

Possible logical operations:

- build
- clean build
- focused build, if repeatedly useful

Notes:

- wrappers should stay very close to the verified repository command pattern

### 4. Test

Purpose:

- invoke the verified primary test workflow for the current shell

Possible logical operations:

- full test
- focused or module-level test, if repeatedly useful

Notes:

- only add focused wrappers if they are used often enough to justify them

### 5. Package

Purpose:

- invoke the verified packaging workflow for the current shell

Possible logical operations:

- package
- package artifact family, if repeatedly useful

### 6. Capability checks

Purpose:

- cheaply verify whether important tools or prerequisites are available

Possible logical operations:

- runtime presence checks
- auxiliary tool presence checks
- setup-required predicate

### 7. Self-checks

Purpose:

- revalidate the assumptions encoded in the local environment knowledge

Possible logical operations:

- verify shell assumptions
- verify preferred wrapper commands
- verify setup assumptions

## Recommended adapter philosophy

Prefer a small shell-native surface such as:

- setup
- build
- test
- package
- self-check

Add more only after repeated use demonstrates clear value.

## When to split adapters

If Linux bash and Windows Git Bash behave materially differently, either:

- keep one bash-family adapter and document the differences clearly, or
- split them into separate adapters when the differences become operationally significant

Do not split prematurely.

## Naming notes

Use shell-appropriate naming and syntax.
Exact command names do not need to be identical across adapters, but the intent should remain aligned where practical.

## Maintenance notes

- Keep this file conceptual and compact.
- Put real command syntax into shell-specific adapter files.
- Put verified workflow commands into `../repo-workflows.md`.
- Put shell syntax caveats into `../shells/*.md`.
