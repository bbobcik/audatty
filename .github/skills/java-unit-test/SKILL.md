---
name: java-unit-test
description: "Use when writing or refactoring Audatty Java unit tests with JUnit Jupiter, AssertJ, parameterized tests, and deterministic shared test utilities."
compatibility: "Audatty targets Java 25 and uses JUnit Jupiter plus AssertJ. Mockito is acceptable for concise interaction tests."
---

# Java Unit Tests

Write behavior-focused deterministic tests.
Default to parameterized tests when a behavior has more than one meaningful case.

## Rules

- Name tests with `should...` when practical.
- Use `// Given`, `// When`, `// Then` only when they improve scanning.
- Keep one behavior per test.
- Use `@ParameterizedTest` unless the behavior is inherently single-case.
- Put movable parts into parameters; keep setup, action, and assertions case-independent.
- Use `@CsvSource` text blocks for compact scalar cases.
- Use `@MethodSource` when cases need rich objects, lambdas, exceptions, or assertions.
- Use AssertJ, including `assertThatThrownBy()` for failure paths with message context.
- Avoid ambient time, randomness, locale, timezone, filesystem, and network unless explicitly under test.

## Placement

- Tests live under `src/test/java/` in the production package.
- Keep one-test helpers private.
- Put module fixtures under `src/testFixtures/java/`.
- Put cross-module generic support in `support:test-utils`.
- Reuse `cz.auderis.audatty.test.SwingTestSupport` for EDT-bound Swing tests.

## Routing

Use `assertj-test-fixtures` for factories, builders, converters, aggregators, reusable AssertJ helpers, test doubles, or Gradle fixture wiring.

## Validation

Run the narrowest useful Gradle test first.
Broaden to the module/full build for shared behavior, fixtures, annotation processing, settings serialization, SSH policy, terminal parsing, or MCP contracts.
