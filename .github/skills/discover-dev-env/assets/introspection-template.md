# Introspection note: REPLACE_ME

This file records deeper machine-local observations for a specific diagnostic area.

Use it only when the current task requires system inspection beyond the normal
routing files such as:

- `INDEX.md`
- `shells/*.md`
- `toolchains.md`
- `repo-workflows.md`
- `setup.md`
- `quirks.md`

Do not use this file for routine workflows.
Do not dump raw command history here.

## Scope

- Topic:
- Machine / host label:
- Platform:
- Shell(s) used during inspection:
- Last verified:
- Related task or problem:
- Related files:

## Why this file exists

Briefly explain why this deeper inspection was needed.

- Trigger:
- What could not be answered by existing `.machine_env/` files:
- Expected future reuse:

## Key findings

Record only the most important verified findings here.

- 
- 
- 

## Verified observations

Use short, structured entries.
Each entry should record what was checked, how it was checked, and what was learned.

### Observation template

- What was checked:
- Command or method:
- Shell:
- Result:
- Interpretation:
- Revalidation trigger:
- Notes:

---

## Observations

### Example observation

- What was checked:
- Command or method:
- Shell:
- Result:
- Interpretation:
- Revalidation trigger:
- Notes:

## Relevant commands

Record only commands that may need to be rerun later.
Prefer concise commands over transcripts.

### Command template

```
REPLACE_ME
```

* Purpose:
* Shell:
* Expected shape of result:
* Notes:

## Important paths, resources, or objects

Use this section only if the topic involves concrete local artifacts.

* Path / object:
* Meaning:
* How verified:
* Notes:

## Cross-references

Summarize what should be reflected elsewhere after this inspection.

* Update `INDEX.md`? yes / no
* Update a shell note? yes / no
* Update `toolchains.md`? yes / no
* Update `setup.md`? yes / no
* Update `quirks.md`? yes / no
* Add or adjust a command adapter? yes / no

Details:

*
*

## What not to keep here

Do not retain:

* long raw terminal transcripts
* speculative conclusions
* duplicated content already present in other `.machine_env/` files
* secrets, tokens, private keys, passwords, or sensitive certificate material
* one-off noise with no likely future reuse

## Maintenance notes

* Keep this file focused on one diagnostic topic.
* Prefer multiple small introspection files over one giant omnibus note.
* When a finding becomes routine operational knowledge, summarize it in a more
  appropriate top-level file and keep only the deep detail here.
* If the topic is no longer relevant, delete or archive the file rather than
  letting stale introspection accumulate.
