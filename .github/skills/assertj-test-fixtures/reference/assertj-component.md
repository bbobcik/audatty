# Reusable AssertJ Components

Use reusable AssertJ support only when repeated assertions hide scenario meaning or produce poor diagnostics.

## Choose

- Direct AssertJ: one-off or already clear.
- `Condition<T>`: repeated named predicate that composes with `has(...)` or `are(...)`.
- Typed accessor: repeated property checks where failure output should name the property.
- Custom `AbstractAssert`: recurring domain object with several fluent domain checks.
- Custom representation: recurring unreadable values such as binary payloads or terminal control sequences.

## Rules

- Keep helpers immutable, side-effect free, deterministic, and test-only.
- Name helpers after observable domain behavior.
- Keep field/property names in assertion descriptions.
- In custom assertions, call `isNotNull()`, return `this`, and include field context in failures.
- Test non-trivial custom assertion behavior.
- Keep formatting bounded and redacted for secrets or terminal output.

## Placement

- Module-owned helpers: test sources or test fixtures near the production type.
- Cross-module generic helpers: `support:test-utils`.
- Prefer package alignment over widening production visibility.

## Avoid

- Duplicating production logic.
- Hiding sensitive values.
- Large mixed-domain utility classes.
- Custom assertions that only rename `isEqualTo`.
- Soft assertions when one failure explains the problem.
