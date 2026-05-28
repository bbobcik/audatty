# Machine environment index

This directory contains machine-local, non-versioned knowledge about how this repository behaves on the current development machine.

Use this file as the entrypoint.
Read linked files only as needed for the current task.

## Current machine summary

- Host / machine label:
- Operating system:
- Current shell family:
- Last verified:
- Repository root:
- Notes:

## Quick routing

### Shell-specific notes

- [Shell note](./shells/REPLACE_ME.md)

### Core local knowledge

- [Repository workflows](./repo-workflows.md)
- [Quirks and resolved issues](./quirks.md)

### Optional detailed files

Add these only when needed:

- `./toolchains.md`
- `./setup.md`
- `./commands/`
- `./introspection/`

## High-value command patterns

Record only the most frequently reused, verified patterns here.

- Build:
- Test:
- Package:
- Setup/bootstrap:
- Other:

## Important warnings

Record only the few machine-specific pitfalls that are important for routine tasks.

- 
- 

## Maintenance notes

- Keep this file short.
- Put shell-specific behavior into `./shells/*.md`.
- Put detailed build/test/package patterns into `./repo-workflows.md`.
- Put newly discovered problems and fixes into `./quirks.md`.
- Do not store secrets in this directory.