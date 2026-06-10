# Test Object Factories And Builders

Use factories/builders only when direct construction obscures scenario data.

## Choose

- Direct construction: one-off simple values.
- Canonical factory: many tests need one valid default object.
- Focused variant method: one field or state is the movable part.
- Builder: several optional fields vary independently.
- Object graph helper: production behavior truly needs the graph.

## Factory Rules

- Defaults are valid, ordinary, and boring.
- Invalid values are explicit in method names.
- Mutable types return fresh instances.
- Names are domain-specific, not `create()` or `demo()`.
- Keep factories near tests for the production type.

## Builder Rules

- Defaults are valid and visible in the builder.
- Methods are domain-oriented.
- Do not mirror production setters mechanically.
- Do not hide scenario-critical values.
- `build()` returns immutable objects or fresh mutable instances.

## Placement

- One-test factories: private to the test.
- Module reusable factories: test fixtures.
- Cross-module generic factories: `support:test-utils`.
- Keep package placement aligned with the production type.

## Avoid

- Invalid canonical defaults.
- Builders for every DTO or record.
- Ambient time, randomness, locale, timezone, filesystem, or network.
- Large mixed-domain fixture classes.
- Factories that assert behavior or duplicate production validation.
