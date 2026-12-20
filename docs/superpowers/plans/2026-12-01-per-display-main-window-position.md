# Per-display main-window position implementation plan

**Goal**  Remember main-window coordinates on opted-in Windows monitors and use them as a fallback for new monitor setups.

**Architecture**  Keep opt-ins in application configuration and learned coordinates in local workspace metadata.
Apply the fallback through the existing desktop placement lifecycle, using the same physical monitor observations as Display Appearance.

**Spec**  [Per-display main-window position](../specs/2026-12-01-per-display-main-window-position-design.md).

## Constraints

- Use the current checkout and preserve the existing redraw changes.
- Keep option editing independent from terminal appearance snapshots and preserve the parent settings transaction.
- Give exact workspace arrangements priority and apply remembered offsets only at startup or a settled topology change.
- Capture only stable normal-state geometry and suppress capture from app-driven placement.
- Use a settled topology and its matching Windows inventory, or retain ordinary placement.
- Keep window size, maximized state, and transport lifetime governed by workspace placement.

## Steps

- [x] Add the application-level opt-in to `ConfigurationTree` with an empty default and round-trip coverage.
- [x] Extend the Display Appearance draft and application preferences save path for independent opt-in, cancellation, and disconnected entries.
- [x] Implement `MainWindowPositions` workspace metadata and test read, write, and preservation of other display positions.
- [x] Verify fallback priority, work-area-relative offsets, disabled or disconnected monitors, and two-sample capture with headless placement tests.
- [x] Integrate startup and settled topology placement in `DesktopWorkspaceLayouts` and reuse `DesktopTerminalDisplayAppearance` for asynchronously sampled monitor identity.
- [x] Exercise the application settings and placement integration with focused tests and update configuration documentation and ADR 0026.

Stop if a matching topology cannot be established and finish that placement decision using the existing recovery path.
Rollback removes the option and its placement hooks without changing saved workspace arrangements or terminal appearance profiles.
