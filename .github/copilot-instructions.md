# Copilot Instructions

`AGENTS.md` is canonical; read it first.
Use `.github/skills` only when a task matches the skill trigger.
Do not duplicate skill details into context unless the task needs that reference.
Use AudEnv for machine-specific paths, shell facts, project commands, and local tool recommendations.
Keep machine-local details in the AudEnv project overlay, not tracked guidance.
Respect the terminal/Swing/SSH/MCP boundaries from `AGENTS.md`.
