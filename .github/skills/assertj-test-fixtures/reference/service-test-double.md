# Service Test Doubles

Choose the least powerful collaborator replacement that makes behavior observable.

## Choose

- Dummy: required but unused collaborator.
- Stub: fixed responses are enough.
- Fake: behavior matters or several tests need the substitute.
- Recording fake: assert sent data without mock coupling.
- Mockito mock: concise interaction verification is clearest.
- Spy: real behavior matters and the partial override is easy to reason about.

## Rules

- Implement only behavior needed by tests.
- Use deterministic in-memory state.
- Fail fast on unsupported operations when silence would hide bugs.
- Expose recorded state through domain-named accessors.
- Return immutable snapshots or fresh mutable values.
- Add reset only when lifecycle constraints require reuse.

## Placement

- One-off doubles: private to the test.
- Module reusable doubles: `src/testFixtures/java/`.
- Cross-module generic doubles: `support:test-utils`.
- Keep package alignment when it avoids widening production APIs.

## Avoid

- Mocking every collaborator by default.
- Fakes that become a second production implementation.
- Hidden threads, sleeps, randomness, ambient time, or network.
- Storing secrets or raw terminal output unless explicitly under test.
- Reusing mutable fake instances across tests without reset semantics.
