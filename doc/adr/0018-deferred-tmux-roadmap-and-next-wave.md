# ADR 0018: Deferred TMUX Roadmap And Next Implementation Wave

## Status

Accepted

## Date

2026-05-30

## Context

ADR 0013 moved the original TMUX-aware phase after terminal protocol and semantic foundations.
Current implementation has advanced beyond the original Phase 3 label.
It now includes Phase 5 network power features, substantial Phase 6 and Phase 7 terminal-semantic foundations, and the
first MCP control-plane slices from ADR 0017.

Native or semi-native TMUX integration still changes the session model.
It should not block stabilization, packaging, diagnostics review, MCP control completion through probes, or non-TMUX
terminal protocol polish.

## Decision

Defer TMUX-aware integration to a later dedicated roadmap phase.
Near-term work proceeds in this order:

1. Documentation sync.
2. Broad codebase cleanup.
3. MCP control completion through diagnostics and no-PTY probes.
   **Completed in this item:** Bounded connection and terminal diagnostics and no-PTY probe tools are available.
   [ADR 0017](0017-comprehensive-mcp-agent-control-surface.md#implementation-roadmap) tracks the rest of the MCP work.
4. Terminal protocol polish that treats TMUX as ordinary terminal traffic only.
5. Stabilization, packaging, diagnostics review, and operational maturity.
   **Completed in this item:** Windows portable packaging and its launcher smoke test are documented in the [build guide](../../README.md).

The stabilized roadmap is now:

1. [x] Phase 0: Project foundation.
2. [x] Phase 1: Minimum functional SSH terminal prototype.
3. [x] Phase 2: Usable single-window client.
4. [x] Phase 3: Multi-session workflow, profiles, and initial MCP.
5. Phase 4: Terminal fidelity and Linux TTY completeness.
   **Core slices completed** in [ADR 0011](0011-phase-4-terminal-fidelity.md).
6. [x] Phase 5: Network power features and file transfer.
7. Phase 6: Terminal protocol foundation.
8. Phase 7: Terminal safety and semantic integration.
9. Phase 8: MCP control completion, terminal polish, and operational maturity.
10. Later dedicated phase: TMUX-aware features.
    [ADR 0027](0027-shell-timeout-prompt-protocol.md) records the delivered timeout companion.

TMUX control mode, native pane/window modeling, pane-specific semantic state, and automatic TMUX session management are
outside Phase 8.
Captured TMUX status redraws may still be used as ordinary terminal-protocol fixtures.

## Consequences

Stabilization and maturity work can proceed before native TMUX decisions.
MCP control-plane work can rely on the semantic session model without waiting for pane identity.
Terminal protocol polish can improve Vim, less, htop, and tmux-as-normal-terminal behavior without committing to native
TMUX semantics.

ADR 0013 and ADR 0014 remain valid for terminal protocol and semantic foundations.
ADR 0017 remains valid for MCP control-plane direction.
This ADR changes only the near-term ordering and explicitly removes TMUX as a blocker for maturity work.
