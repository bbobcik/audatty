---
name: assert-test-fixtures
description: "Use this skill to implement or refactor Java test support code: object factories, builders, canonical instances, parameter converters/aggregators, AssertJ reusable assertion components, service test doubles, and Gradle dependency wiring for test fixtures."
compatibility: "Minimum requirements are JDK 17, JUnit 5, and AssertJ 3.27. Mockito may be used when interaction-oriented test doubles are appropriate."
---

# Implement test support code for Java tests

Create test support code that makes tests concise, deterministic, expressive, and low in boilerplate.

The focus of this skill is reusable support for the "Given" and "Then" phases of tests:

- creating domain objects and DTOs
- decoding structured test parameters
- providing reusable assertion components
- replacing service dependencies with suitable test doubles
- wiring reusable test fixtures into Gradle source sets correctly

Prefer the lightest mechanism that keeps test code readable and diagnostic.
Do not introduce heavyweight abstractions unless repeated usage justifies them.

## Scope

This skill covers these areas:

1. **Object factories, builders, canonical instances**
    - creating valid default objects
    - providing focused variants
    - using test builders only when they improve readability

2. **Parameterized-test input mapping**
    - converting one compact source cell into one custom parameter
    - aggregating multiple source columns into one custom parameter
    - keeping data-driven tests dense in useful data and light in parsing boilerplate

3. **AssertJ reusable assertion components**
    - reusable `Condition<T>`
    - typed field assertion accessors returning built-in AssertJ assertion types
    - custom `AbstractAssert` subclasses only in well-justified cases

4. **Service test doubles**
    - dummy, stub, fake, recording fake, Mockito-based mock/spy
    - choosing the least powerful mechanism that matches the test intent

5. **Gradle dependency wiring for test fixtures**
    - choosing `testFixturesApi` vs `testFixturesImplementation`
    - exposing reusable fixture dependencies transitively to consuming modules
    - declaring external libraries through `gradle/libs.versions.toml`

## How to choose the detailed guidance

Follow the first matching category below.

### Use `reference/test-object-factory.md` when

The task is mainly about constructing objects directly in Java test code:

- canonical valid instances
- focused object variants
- test builders
- aggregate/object graph setup
- avoiding repetitive constructor noise

### Use `reference/param-converter.md` when

The task is mainly about parameterized tests:

- `@CsvSource` or other parameter sources
- converting one textual cell to one custom parameter
- aggregating several columns into one object
- deciding between converter, aggregator, or `@MethodSource`

### Use `reference/assertj-component.md` when

The task is mainly about reusable assertion logic:

- repeated domain predicates
- `Condition<T>`
- field-specific assertion accessors
- deciding whether a custom `AbstractAssert` class is justified
- custom representation formatting for clearer failures

### Use `reference/service-test-double.md` when

The task is mainly about replacing a service dependency:

- fake integration-point behavior
- in-memory repositories or gateways
- recording sent messages or requests
- deciding between stub, fake, Mockito mock, or spy

### Use `reference/gradle-project.md` when

The task is mainly about Gradle wiring for shared test fixtures:

- choosing `testFixturesApi` vs `testFixturesImplementation`
- making fixture dependencies transitively available to downstream modules
- wiring `testFixtures(project(...))` dependencies between modules
- adding third-party test-fixture libraries through `gradle/libs.versions.toml`

## Core decision rules

Apply these defaults unless the codebase has a strong contrary convention.

- Prefer plain built-in JUnit and AssertJ features before adding custom infrastructure.
- Prefer canonical factories and focused variants before introducing builders.
- Prefer parameter aggregation over mini-languages when one object maps naturally to several columns.
- Prefer `Condition<T>` or small assertion helpers before creating a full custom AssertJ class.
- Prefer handwritten fakes for behavior-rich collaborators.
- Prefer Mockito for interaction-focused one-off tests.
- Prefer deterministic defaults: no ambient time, randomness, locale, timezone, filesystem, or network dependence unless
  the test explicitly requires it.
- Prefer fresh mutable instances per test.
- Keep helper APIs small, cohesive, and domain-oriented.
- Prefer `testFixturesApi` for dependencies that reusable fixtures expose to
  downstream consumers.
- Prefer `testFixturesImplementation` only for fixture-internal helpers that do
  not leak into consuming modules.
- Prefer version-catalog aliases from `gradle/libs.versions.toml` for external
  libraries; do not use direct artifact coordinates in Gradle build scripts.

## Important constraints

- Do not mix unrelated concerns into one large utility class.
- Do not generate abstractions whose only effect is to rename trivial one-line code.
- Do not hide important domain semantics behind overly generic helpers.
- Do not create invalid objects as normal defaults unless the method name explicitly states that.
- Do not default to mocking everything.
- Do not default to builders for every DTO or record.

## Source placement conventions

- Put reusable fixture support in the same package as the production type it supports.
- In Gradle modules using `java-test-fixtures`, place reusable shared fixture code under `src/testFixtures/java/`.
- Keep private, one-test-only helpers local to the test class or `src/test/java/`.

## References

- `reference/test-object-factory.md`
- `reference/param-converter.md`
- `reference/assertj-component.md`
- `reference/service-test-double.md`
- `reference/gradle-project.md`

## Expected outcome

The resulting test support code should:

- reduce repetition
- improve readability of tests
- produce better diagnostics on failure
- remain clearly test-oriented
- favor simple, stable, reusable patterns over framework ornament