# Implementing fake services and related test doubles for Java tests

When tests depend on a service interface that represents an integration point or
a non-trivial collaborator, prefer the lightest test double that keeps the test:

- deterministic
- readable
- rich in scenario data
- low in setup boilerplate
- strong in failure diagnostics

Do not default to Mockito for every dependency.
Do not default to a handwritten fake for every dependency either.

Choose the mechanism that best matches the behavior the test needs to express.

## Primary goal

The test should emphasize domain behavior and scenario intent, not wiring ceremony.

A good fake service or other test double should:

- make the scenario obvious
- expose only the knobs the test really needs
- avoid accidental complexity
- fail clearly when used incorrectly
- remain obviously non-production code

## Terminology

Use the standard distinctions consistently.

- **Dummy**:
  an object passed only to satisfy a parameter and not actually used

- **Stub**:
  returns predefined answers to specific calls; usually little or no internal behavior

- **Fake**:
  has a working but simplified implementation; suitable for tests, not for production

- **Mock**:
  focuses on verifying expected interactions

- **Spy**:
  records interactions while delegating to real or fake behavior

Prefer these terms in code and documentation.
Do not call every test double a “mock”.

## Decision rules

Choose the least powerful mechanism that fits.

### Prefer a dummy when

- the collaborator is irrelevant to the scenario
- the test only needs a non-null placeholder
- no behavior or verification is required

### Prefer a stub when

- the test needs canned responses
- behavior is simple and static
- interaction verification is not the main point
- a handwritten implementation would be trivial but not reusable enough to justify a fake

### Prefer a fake when

- the collaborator has meaningful behavior that is easier to model than to mock
- several tests need the same simplified behavior
- in-memory state makes tests clearer
- the collaborator is conceptually an integration point
- the fake can expose useful diagnostics, such as recorded inputs or current in-memory contents

Typical examples:

- in-memory repository
- fake HTTP gateway
- fake message publisher
- fake clock-backed scheduler
- fake feature-flag service
- fake external lookup service

### Prefer Mockito when

- the test primarily checks interactions
- the dependency has little domain behavior of its own
- a handwritten fake would mostly repeat trivial plumbing
- one-off behavior is easiest to express with stubbing and verification

Mockito is a mocking framework intended for readable stubbing and verification,
so use it where interaction-oriented tests really benefit from it.

### Prefer a spy when

- some real or fake behavior is useful
- but the test also needs to inspect or verify interactions
- and a dedicated recording fake would be heavier than necessary

## Default preference order

Unless there is a clear reason otherwise, prefer:

1. dummy
2. stub
3. fake
4. Mockito mock
5. spy

This is not because mocks are bad.
It is because over-mocking often shifts tests away from business behavior and toward incidental call choreography.

## General principles

For all fake services and related test doubles:

- keep behavior deterministic
- keep APIs small and domain-oriented
- keep defaults safe and unsurprising
- expose scenario setup through clear methods
- expose verification state explicitly when useful
- fail fast on unsupported operations
- do not silently simulate behavior the test did not ask for
- avoid hidden time, random, locale, timezone, filesystem, or network dependencies

## Source conventions

Prefer one cohesive test-double class per service abstraction or scenario family.

Recommended naming:

- `FakePaymentGateway`
- `StubTariffLookupService`
- `RecordingNotificationSender`
- `DummyMetricsPublisher`

If the implementation is Mockito-based and local to one test, keep it in the test.
If it is reusable across multiple tests, place it in `src/testFixtures/java/` when module sharing is needed.

Do not place service doubles into generic `...Fixtures` utility classes unless the project deliberately uses that style
for all reusable test support.

## What a good fake service looks like

A fake service should usually provide:

- a small in-memory state model
- clear setup methods
- deterministic behavior
- optional recording of calls or emitted events
- explicit inspection methods for assertions

A fake is strongest when the test reads like domain prose.

### Example

Suppose production code depends on:

```java
public interface ExchangeRateService {
    BigDecimal rateFor(String pair);
}
```

A good fake can model the behavior directly:

```java
public final class FakeExchangeRateService implements ExchangeRateService {

    private final Map<String, BigDecimal> rates = new LinkedHashMap<>();
    private final List<String> requestedPairs = new ArrayList<>();

    public FakeExchangeRateService withRate(String pair, BigDecimal value) {
        rates.put(pair, value);
        return this;
    }

    public List<String> requestedPairs() {
        return List.copyOf(requestedPairs);
    }

    @Override
    public BigDecimal rateFor(String pair) {
        requestedPairs.add(pair);
        if (!rates.containsKey(pair)) {
            throw new IllegalStateException("No fake exchange rate configured for pair: " + pair);
        }
        return rates.get(pair);
    }
}
```

Usage:

```java
@Test
void shouldConvertAmountUsingConfiguredRate() {
    final FakeExchangeRateService rates = new FakeExchangeRateService()
        .withRate("EUR/CZK", new BigDecimal("25.10"));
    // test logic
    assertThat(rates.requestedPairs()).containsExactly("EUR/CZK");
}
```

This is usually better than a mock when the service concept has meaningful domain behavior.

## Fake service design rules

When implementing a fake:

1. Model only the behavior needed by tests.
2. Prefer in-memory state over elaborate mocking chains.
3. Provide fluent setup methods where they improve readability.
4. Expose read-only inspection views for assertions.
5. Throw clear exceptions for unsupported or unconfigured operations.
6. Keep threading model simple unless concurrency is the subject of the test.
7. Do not mimic production infrastructure details unless they matter to the scenario.
8. Keep the fake obviously test-only.

## Recording fakes

A fake often becomes more useful when it records its usage.

This is preferable to Mockito verification when:

- the sequence or payload of domain events matters
- tests benefit from asserting on recorded data structures
- the collaborator conceptually “collects” outputs

### Example: recording publisher

```java
public interface NotificationSender {
    void send(NotificationMessage message);
}
```

```java
public final class RecordingNotificationSender implements NotificationSender {

    private final List<NotificationMessage> sentMessages = new ArrayList<>();

    @Override
    public void send(NotificationMessage message) {
        sentMessages.add(message);
    }

    public List<NotificationMessage> sentMessages() {
        return List.copyOf(sentMessages);
    }
}
```

Usage:

```java
@Test
void shouldSendFailureNotification() {
final RecordingNotificationSender sender = new RecordingNotificationSender();

    // test logic

    assertThat(sender.sentMessages())
            .singleElement()
            .extracting(NotificationMessage::subject)
            .isEqualTo("Simulation failed");
}
```

This pattern often yields more informative assertions than interaction counting alone.

## Stubs

A stub is appropriate when behavior is static and simple.

Prefer a stub when:

- only one or two canned responses are needed
- no meaningful in-memory model is required
- recording or interaction inspection is unnecessary

### Example

```java
public final class StubFeatureFlagService implements FeatureFlagService {

    private final Map<String, Boolean> values = new HashMap<>();

    public StubFeatureFlagService withFlag(String key, boolean enabled) {
        values.put(key, enabled);
        return this;
    }

    @Override
    public boolean isEnabled(String key) {
        return values.getOrDefault(key, false);
    }
}
```

This is still a valid handwritten test double, but it is intentionally simpler and less behavior-rich than a fake.

## Mockito-based doubles

Mockito can be used when the test is really about interaction or when a lightweight one-off stub is clearer than a
dedicated handwritten class.

Use Mockito selectively.

### Good use cases

- verify that a dependency was called with particular arguments
- verify no call happened
- stub one or two responses for a simple collaborator
- keep a local test compact when no reusable fake is warranted

### Avoid Mockito when

- the collaborator has meaningful domain behavior that is easier to model directly
- the setup becomes a long chain of `when(...).thenReturn(...)`
- the test starts verifying internal choreography rather than business outcome
- several tests would benefit from a shared behavioral model

### Example

```java
@Test
void shouldDelegateMessagePublishing() {
    final MessagePublisher publisher = mock(MessagePublisher.class);
    // test logic
    verify(publisher).publish(argThat(msg -> msg.topic().equals("simulation.done")));
    verifyNoMoreInteractions(publisher);
}
```

Mockito is appropriate here because the point is the interaction itself.

## Hybrid pattern: fake plus Mockito

Sometimes the best test support is a fake with a small Mockito-based collaborator inside,
or a fake wrapped in a spy.

Use this only when it makes the test simpler, not more magical.

Typical use case:

- fake provides domain behavior
- Mockito verifies one specific interaction edge

Do not compose test-double mechanisms unless there is a concrete readability benefit.

## State-based vs interaction-based testing

Prefer state-based assertions when the business outcome can be observed directly.

Prefer interaction-based assertions when:

- the collaborator’s observable effect is the interaction itself
- or state-based verification would be awkward or indirect

Handwritten fakes usually support state-based testing well.
Mockito usually supports interaction-based testing well.

Do not verify interactions merely because Mockito makes it easy.

## Failure behavior

Every fake or stub should make misuse obvious.

Preferred behaviors:

- throw clear exception when required test setup is missing
- reject unsupported operations explicitly
- expose current configured state when feasible in failure messages

Avoid silent fallback behavior unless the fallback is part of the fake’s documented semantics.

### Good example

```java
throw new IllegalStateException("No fake response configured for customerId: " + customerId);
```

This is better than returning `null` and letting the test fail elsewhere.

## Determinism rules

Fake services must not depend on ambient runtime state unless that is the explicit subject of the test.

Avoid inside fakes:

- `Instant.now()`
- random UUIDs
- real network calls
- real filesystem access
- system-default timezone or locale
- background threads unless explicitly controlled

If time matters, inject a clock or explicit timestamps.
If IDs matter, use fixed values.

## Concurrency guidance

Most fake services should be single-threaded and simple.

Only add thread safety when:

- production code under test actually invokes the fake concurrently
- and the concurrency behavior is relevant to the scenario

If thread safety is required:

- make it explicit
- use straightforward synchronization
- document the intended concurrency guarantees

Do not add concurrency complexity preemptively.

## Reset and lifecycle

Prefer a fresh fake instance per test.

Avoid reusable mutable singleton fakes.
Avoid `reset()` methods unless test framework constraints make them necessary.

Fresh instances usually produce:

- simpler isolation
- fewer inter-test leaks
- more obvious scenario setup

## AssertJ support for fakes

For richer tests, fake services may expose state that can be asserted with built-in AssertJ,
conditions, or dedicated custom assertions.

Prefer plain assertions first.

Example:

```java
assertThat(fake.sentMessages())
  .extracting(NotificationMessage::subject)
  .containsExactly("Simulation started", "Simulation finished");
```

Introduce custom AssertJ components only if fake-state assertions themselves become repetitive.

## Javadoc requirements

For reusable fake services, add Javadoc that explains:

- what production abstraction is being replaced
- what behavior is intentionally modeled
- what behavior is intentionally omitted
- what defaults apply
- what methods are intended for setup
- what methods are intended for inspection/assertion

This helps prevent misuse and accidental overreach.

## Test requirements for fake services

Reusable fake services should themselves be tested.

Cover at least:

- happy-path configured behavior
- behavior when required setup is missing
- recording/inspection output
- edge cases around repeated calls
- unsupported operations, if any
- concurrency only if intentionally supported

Do not assume that fake code is too simple to need tests.

## Anti-patterns

Avoid the following:

- calling every test double a mock
- defaulting to Mockito for behavior-heavy collaborators
- defaulting to handwritten fakes for trivial one-off interactions
- building large “god fakes” that simulate too much of production
- hiding test setup in constructors with many parameters
- silent default behavior that masks missing configuration
- leaking mutable internal collections
- sharing mutable fake instances across tests
- mixing domain behavior, assertion helpers, and unrelated fixtures into one large utility class
- verifying internal call choreography when a direct state-based assertion would be clearer

## Summary

Choose the lightest service double that preserves readability and intent:

- dummy for unused collaborators
- stub for canned answers
- fake for simplified working behavior
- Mockito mock for interaction-focused tests
- spy only when mixed behavior and verification are both needed

Prefer handwritten fakes for behavior-rich integration points.
Prefer Mockito for concise one-off interaction checks.
The final test should emphasize scenario meaning, not double-management ceremony.