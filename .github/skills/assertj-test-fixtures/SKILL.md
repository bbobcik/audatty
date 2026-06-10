---
name: assertj-test-fixtures
description: "Use when implementing or refactoring Audatty Java test support: factories, builders, converters, aggregators, AssertJ helpers, test doubles, or Gradle test-fixture wiring."
compatibility: "Audatty targets Java 25 and uses JUnit Jupiter plus AssertJ. Mockito is acceptable for concise interaction tests."
---

# AssertJ And Test Fixtures

Create reusable test support only when it improves clarity, determinism, or diagnostics.

## Route To References

- Object creation or builders: `reference/test-object-factory.md`
- CSV converters, aggregators, or parameter annotations: `reference/param-converter.md`
- AssertJ conditions, accessors, custom assertions, representation: `reference/assertj-component.md`
- Dummy, stub, fake, recording fake, Mockito mock, or spy: `reference/service-test-double.md`
- Gradle fixture wiring: `reference/gradle-project.md`

## Defaults

- Prefer direct construction for one-off values.
- Prefer factories before builders.
- Prefer `Condition<T>` or typed helpers before custom `AbstractAssert`.
- Prefer handwritten fakes for behavior-rich collaborators.
- Prefer Mockito for concise one-off interaction checks.
- Keep helpers small, domain-oriented, test-only, and near the production type.
- Put module fixtures under `src/testFixtures/java/`; use `support:test-utils` only for cross-module generic helpers.
- Put versions and aliases in `gradle/libs.versions.toml`; use catalog aliases or bundles in module builds.
- Use `testFixturesApi` only for dependencies exposed by fixture public APIs.

## Avoid

- Large utility classes.
- Builders for every DTO or record.
- Mocks where a fake is clearer.
- CSV mini-languages.
- Custom assertions that rename one-line AssertJ calls.
- Helpers that hide domain semantics.
