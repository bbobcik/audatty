# Gradle Test-Fixture Wiring

Use `src/testFixtures/java/` only when more than one test class or another module benefits.
Keep one-test helpers in `src/test/java/`.

## Rules

- Apply `java-test-fixtures` only to modules that publish reusable fixtures.
- Put external dependency versions and aliases in `gradle/libs.versions.toml`.
- Prefer `libs.bundles.*` for coherent dependency groups.
- Avoid direct external artifact coordinates in module build scripts.
- Use `testFixturesApi` when fixture public signatures expose the dependency.
- Use `testFixturesImplementation` when the dependency is fixture-internal.
- Consumers use `testImplementation testFixtures(project(':module'))`.

## Checklist

- Helper reuse justifies fixture publication.
- Owning module is the natural home.
- Public fixture API dependencies use `testFixturesApi`.
- Internal fixture dependencies use `testFixturesImplementation`.
- External dependencies use catalog aliases.
- A narrow Gradle test task proves the wiring.

## Avoid

- Publishing fixtures from a module that does not own the production type.
- Adding `java-test-fixtures` to every module by default.
- Leaking implementation dependencies through fixture APIs.
- Duplicating helpers across modules instead of extracting deliberately.
