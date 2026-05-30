# Working with Gradle dependencies for test fixture source sets

When reusable Java test support lives in `src/testFixtures/java`, the Gradle
wiring matters as much as the fixture code itself.

This reference covers how to declare dependencies for shared test fixtures in
this project.

It focuses on:

- choosing `testFixturesApi` vs `testFixturesImplementation`
- making reusable fixture dependencies available to consuming modules
- wiring dependencies on other modules' test fixtures
- declaring external libraries through `gradle/libs.versions.toml`

It does **not** cover:

- object-factory design
- parameterized-test converters or aggregators
- AssertJ component design
- service doubles

The goal is simple: reusable fixtures should be easy to consume from other
modules without repeating the same dependency declarations everywhere.

## Primary goal

When one module consumes another module's test fixtures, the downstream module
should receive the fixture types and the libraries those fixtures expose.

In this project, that means the default choice for most reusable fixture
dependencies is `testFixturesApi`.

## Default rule

Use `testFixturesApi` unless the dependency is clearly an internal detail of the
fixture implementation.

Why this is the default here:

- shared fixtures are often consumed across modules
- fixture helper types commonly appear in public fixture method signatures,
  return types, assertions, or test setup code
- `testFixturesApi` projects those dependencies transitively to modules that use
  `testFixtures(project(":module"))`
- this avoids repeated dependency declarations in every consuming module

## Use `testFixturesApi` when

Choose `testFixturesApi` when a dependency is part of the reusable fixture
surface.

Typical cases:

- a fixture method returns or accepts a type from that dependency
- a reusable assertion helper depends on that library in its public API
- a downstream module consuming the fixture would otherwise need to duplicate
  the same dependency
- the dependency is another module's shared test fixtures

Typical examples in this repository include:

- `testFixturesApi testFixtures(project(':aflex-core'))`
- `testFixturesApi testFixtures(project(':aflex-nifi-api'))`
- `testFixturesApi libs.bundles.nifiTestLibs`
- `testFixturesApi libs.nifiStandardProcessors`

These patterns are already used in `aflex-nifi-api/build.gradle` and
`aflex-nifi/build.gradle`.

## Use `testFixturesImplementation` when

Choose `testFixturesImplementation` only when the dependency stays fully behind
fixture internals.

Typical cases:

- a parser or serializer is used only inside fixture implementation code
- helper infrastructure is needed to build fixture data, but its types do not
  appear in the fixture API
- consuming modules should not need that library to compile their own tests

A good repository example is `buildSrc/build.gradle`, where Jackson libraries
support fixture-internal YAML parsing and are therefore kept in
`testFixturesImplementation`.

## External dependencies must use the version catalog

For third-party libraries, do not place direct artifact coordinates in
`build.gradle` files.

Instead:

1. add the library or bundle in `gradle/libs.versions.toml`
2. reference it through the `libs` extension in the build script
3. prefer an existing alias or bundle when one already matches the need
4. group related libraries into bundles when they are commonly used together

This project rule is mandatory for test-fixture dependencies just as it is for
main-source dependencies.

## Project-specific conventions to preserve

### `testFixtures.java-conventions` already provides a baseline

The shared convention plugin applies `java-test-fixtures` and adds:

```groovy
dependencies {
    testFixturesApi libs.bundles.testFixtureApi
}
```

That means common fixture-facing test libraries already start on the API side.
Additional reusable fixture dependencies should usually follow the same pattern.

### Prefer transitive fixture exposure across modules

When one module publishes fixture helpers for use in another module, prefer API
exposure so consumers do not need to rediscover the whole dependency graph.

Typical project pattern:

```groovy
dependencies {
    testFixturesApi testFixtures(project(':aflex-core'))
    testFixturesApi project(':support:test-utils')
    testFixturesApi libs.bundles.nifiTestLibs
    testFixturesApi libs.nifiStandardProcessors
}
```

Use `testFixturesImplementation` only for genuinely internal support code.

## Decision checklist

Before editing a module's fixture dependencies, check these questions:

- Will a consuming module import, construct, or assert against types from this
  dependency?
- Does a reusable fixture method signature expose this dependency directly or
  indirectly?
- Is the dependency another module's shared test fixtures?
- Is the dependency third-party, and if so, is it already defined in
  `gradle/libs.versions.toml`?
- Is `testFixturesImplementation` justified because the dependency is fully
  internal to fixture implementation?

If the answer to the first three questions is yes, `testFixturesApi` is usually
correct.

## What to avoid

Do not:

- default to `testFixturesImplementation` for reusable shared fixtures
- add a third-party dependency directly in a `build.gradle` file
- duplicate the same fixture-facing dependency in every consuming module when a
  transitive API dependency would express the relationship correctly
- hide a fixture's real dependency surface when downstream modules must compile
  against it

## Expected outcome

Good Gradle wiring for test fixtures should:

- keep shared fixtures easy to consume across modules
- minimize repeated dependency declarations
- make transitive fixture dependencies explicit
- preserve the repository rule of catalog-managed external dependencies
- stay consistent with the existing `testFixtures.java-conventions` plugin and
  module build scripts

