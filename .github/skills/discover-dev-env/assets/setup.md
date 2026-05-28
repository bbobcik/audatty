# Repository setup and bootstrap

This file records repository-local environment setup that may be required before
build, test, package, or other development workflows work correctly.

Use this file for setup steps that are specific to this repository on the current machine.

## Scope

- Last verified:
- Current shell(s) covered:
- Notes:

## Setup overview

- Is setup required before routine work?
- When is setup needed?
- Is setup one-time, per shell session, or per task?
- Notes:

## Setup entrypoints

Record the actual repository-local setup entrypoints that matter.

### Primary setup method

- Shell:
- Method type: source / dot-source / call / execute / other
- Command:
- Preconditions:
- Effect:
- Notes:

### Alternative setup methods

- Shell:
- Method type:
- Command:
- Why alternative exists:
- Notes:

## Environment effects

Record only effects that matter to later tasks.

- Variables set:
- PATH changes:
- Profile activation:
- Working directory assumptions:
- Notes:

## Verification

How to tell that setup succeeded:

- Shell:
- Verification command:
- Expected result:
- Notes:

## Common failure modes

- Symptom:
- Likely cause:
- Resolution:
- Notes:

## Setup-dependent workflows

Record only workflows that require setup first.

- Workflow:
- Setup dependency:
- Shell:
- Notes:

## Maintenance notes

- Keep this file focused on setup and bootstrap only.
- Put shell syntax details into `./shells/*.md`.
- Put steady-state command usage into `./repo-workflows.md`.
- Put specific failure stories and resolutions into `./quirks.md`.
