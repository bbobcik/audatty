---
name: java-unit-test
description: "Use this skill to write or refactor Java unit tests with JUnit 5, AssertJ, parameterized tests, and deterministic shared test utilities."
compatibility: "Minimum requirements are JDK 17, JUnit 5, and AssertJ 3.27. Mockito may be used when interaction-oriented tests are genuinely the simplest choice."
---

# Write JUnit 5 unit tests for Java code

Create unit tests that are behavior-focused, deterministic, expressive, and
light in boilerplate.

The focus of this skill is test code that makes the scenario obvious:

- expressing one behavior clearly with one focused test method
- using `@ParameterizedTest` as the default structure whenever a behavior has
  more than one meaningful case
- keeping data-driven tests dense in meaning and light in boilerplate
- using AssertJ assertions with clear diagnostics
- reusing shared utilities from `:support:test-utils` before inventing
  ad hoc helpers

Prefer the lightest parameterized test structure that keeps the scenario obvious.
Do not introduce ceremony, parsing logic, or framework machinery unless
repeated usage justifies it.

## Scope

This skill covers these areas:

1. **Focused single-behavior unit tests**
    - one behavior per test method
    - Given / When / Then structure
    - readable setup with low incidental noise

2. **Data-driven parameterized tests**
    - `@ParameterizedTest` with `@CsvSource`
    - text-block test tables
    - compact scenario matrices with meaningful columns
    - converters or aggregators when plain strings become noisy

3. **Failure-path and exception tests**
    - validation failures
    - malformed input
    - asserting exception type and message context

4. **Deterministic test collaborators and shared utilities**
    - stable clocks, IDs, and compact parameter conversion
    - reusing helpers from `:support:test-utils`
    - avoiding ambient randomness, time, and environment dependence

5. **Handoff to reusable test support**
    - recognizing when a test needs shared fixtures
    - recognizing when assertion helpers should move out of the test body
    - delegating object factories and assertion components to the
      `assert-test-fixtures` skill

## How to choose the detailed guidance

Follow the first matching category below.

### Use one focused `@Test` only when

The task is mainly about one behavior with exactly one meaningful scenario:

- there is a clear guarantee that no other input, state, mode, or outcome case
  belongs to the same behavior
- one input shape already tells the whole story
- adding a parameter table would make the test harder to scan
- the setup is small and specific to one case
- the assertions are tightly tied to one outcome

### Use `@ParameterizedTest` with `@CsvSource` when

The task is mainly about the same behavior across one or more variable cases:

- there is no guarantee that the behavior has only a single meaningful case
- the test has identifiable movable parts such as input, mode, state,
  expected result, expected exception, or expected diagnostic
- the case-independent action and assertion can stay in a simplified body
- each row represents a meaningful business, protocol, or boundary case
- even the first implemented case is likely to be joined by adjacent cases later

### Use `:support:test-utils` when

The task needs deterministic or reusable test infrastructure:

- controlled clock behavior via `TestClockControl`
- deterministic ID generation via `TestIdProducer`
- compact enum-set parameter inputs via `EnumSetSpec`
- shared test helpers that are useful across several modules

### Use the `assert-test-fixtures` skill when

The task is mainly about reusable support code rather than the test body:

- object factories or test builders
- parameter converters or aggregators
- AssertJ reusable assertion components
- service fakes, stubs, or other test doubles
- reusable shared fixture wiring in `src/testFixtures/java`

## Core decision rules

Apply these defaults unless the codebase has a strong contrary convention.

- Prefer test method names that start with `should` and describe the expected
  behavior.
- Prefer explicit `// Given`, `// When`, and `// Then` sections.
- Prefer one behavior per test method.
- Default to `@ParameterizedTest` unless the behavior is guaranteed to have
  exactly one meaningful case.
- Design a test by first identifying its movable parts, factoring those parts
  into parameters, and keeping setup, action, and assertions case-independent.
- Prefer `@CsvSource` for compact scalar case tables, and `@MethodSource` when
  cases are richer objects or exception/assertion expectations.
- Prefer `@CsvSource` text blocks for compact, readable parameter tables.
- Prefer scenario columns that carry domain meaning over parser-oriented helper
  columns.
- Prefer custom converters, aggregators, or shared annotations when one textual
  cell should represent one richer test input.
- Prefer `assertThat()` and related AssertJ entry points for all assertions.
- Prefer soft assertions when the test verifies several related properties of
  the same result.
- Prefer asserting on the domain object itself when verifying several of its
  properties.
- Prefer AssertJ fixture helpers such as `Condition<T>` providers
  and `fooAssert(actual)` accessors that preserve the property name in the
  assertion description.
- Prefer `assertThat(result).has(foo("x")).has(bar("y"))` or
  `assertThat(result).satisfies(r -> fooAssert(r).contains("x"))` over inline
  property extraction such as `assertThat(result.foo()).isEqualTo("x")` when
  the object is a reusable domain carrier or DTO.
- Prefer `assertThatThrownBy()` for failure paths that should verify exception
  type and forensic message content.
- Prefer deterministic inputs: no ambient time, randomness, locale, timezone,
  filesystem, or network dependence unless the test explicitly requires it.
- Prefer `:support:test-utils` before adding another generic clock, ID,
  ordering, or parameter-conversion helper.
- Prefer local helper methods for one-test-class setup and shared fixtures only
  when reuse actually exists.
- Prefer reusable support in `src/testFixtures/java` when the same test helper
  benefits several test classes in the module.

## Important constraints

- Do not collapse several unrelated behaviors into one long test.
- Do not write a plain `@Test` merely because only one case is currently being
  implemented; use `@Test` only when the single-case nature is inherent to the
  behavior.
- Do not write loops inside one test when `@ParameterizedTest` would express
  the same intent more clearly.
- Do not let per-case setup or assertions branch inside the test body when the
  variation can be represented directly as parameters.
- Do not fill parameter tables with cryptic encodings that force the reader to
  decode a mini-language before understanding the scenario.
- Do not parse complex structured input manually inside the test body when a
  converter, aggregator, fixture, or helper would keep the test table cleaner.
- Do not repeatedly extract carrier properties inline in assertions when a
  reusable object-level AssertJ fixture can keep the tested property name and
  better diagnostics.
- Do not assert only broad success or failure when the important observable
  behavior is more specific.
- Do not depend on current time or random IDs without an explicit deterministic
  control.
- Do not duplicate generic helpers that already belong in `:support:test-utils`.
- Do not move reusable object factories or assertion components into this skill;
  route those concerns to `assert-test-fixtures`.

## Source placement and shared facilities

- Put unit tests under `src/test/java/` in the same package as the production
  type they cover.
- Keep private one-test-class helpers local to the test class when reuse is low.
- Put module-local reusable test support under `src/testFixtures/java/`.
- Use module `:support:test-utils` for cross-module generic test facilities.
- Prefer existing shared utilities from `:support:test-utils`, such as:
    - `org.example.test.time.TestClockControl` for deterministic time control
    - `org.example.test.TestIdProducer` and `TestIdProducerControl` for stable
      generated identifiers
    - `org.example.test.enums.EnumSetSpec` for compact enum-set parameters in
      data-driven tests
- If a helper is generic and useful across several modules, prefer adding it to
  `:support:test-utils` instead of duplicating it locally.
- If a helper is domain-specific to one module or one production type, keep it
  in that module's test sources or test fixtures.

## References

- `:support:test-utils`
- `.github/skills/assertj-test-fixtures/SKILL.md`

## Expected outcome

The resulting JUnit 5 tests should:

- make the tested behavior easy to understand at a glance
- keep test data dense in meaning and light in boilerplate
- use parameterized tests by default unless the tested behavior is inherently
  single-case
- make the movable parts of the behavior explicit as case parameters
- produce clear assertion failures with useful context
- remain deterministic and stable across repeated runs
- reuse shared test utilities and fixtures instead of reinventing them

