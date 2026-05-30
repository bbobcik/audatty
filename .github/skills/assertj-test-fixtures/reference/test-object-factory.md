# Implementing object factories, builders, and canonical instances for Java tests

When tests need domain objects, DTOs, requests, aggregates, or other data-carrying
types, provide test support that makes object creation:

- concise
- deterministic
- semantically clear
- easy to customize
- low in boilerplate

This reference covers object factories, canonical instances, and test-oriented builders.

It does **not** cover:

- parameterized-test converters and aggregators
- fake services and other service doubles
- AssertJ custom assertion components

The goal is efficient "Given" construction with high signal and low ceremony.

## Primary goal

The test should emphasize scenario meaning, not object assembly mechanics.

A good object-construction fixture should:

- provide at least one valid default object
- allow focused customization of the few fields relevant to the scenario
- keep defaults deterministic and domain-valid
- avoid duplicated setup across tests
- avoid forcing tests to supply irrelevant data

## Decision rules

Choose the lightest construction mechanism that fits the production type and test usage.

### Prefer a canonical instance factory when

- the type is small and usually used in one valid default shape
- tests only occasionally customize it
- construction is simple enough that a builder would be overkill

Typical examples:

- small immutable DTOs
- records with few fields
- simple value objects
- request objects with only a few relevant fields

### Prefer targeted factory variants when

- a small number of fields are commonly varied
- full builders would be too heavy
- the customized variants remain easy to name clearly

Typical examples:

- `activeCustomer()`
- `orderWithStatus(CANCELLED)`
- `requestWithHeader("X", "Y")`

### Prefer a test builder when

- the type has many fields
- several fields are optional
- tests frequently vary only one or two fields at a time
- constructor calls are noisy or hard to read
- named fluent methods improve clarity substantially

Typical examples:

- entities and aggregates
- wide request/response models
- domain graphs with optional parts
- types with many semantically different attributes

### Prefer direct construction in the test when

- the type is tiny
- the construction is already obvious
- reuse is low
- introducing fixture support would add more indirection than value

Do not create shared fixture infrastructure for one trivial constructor call.

## General principles

For all object-construction fixtures:

- defaults must be valid
- defaults must be deterministic
- names must reflect domain meaning
- APIs must stay small and cohesive
- customization should be focused
- irrelevant fields should not dominate test setup
- the fixture code should not obscure important scenario data

## Canonical instances

A canonical instance is the standard valid object for a type.
It serves as the default starting point for tests.

Use canonical instances when:

- most tests need a normal valid object
- the type has a natural ordinary state
- the value is useful as a base for modification

### Rules

When implementing a canonical instance:

1. Make it valid according to production invariants.
2. Make it stable across runs.
3. Use realistic, semantically meaningful values.
4. Avoid ambient runtime dependencies.
5. Return a fresh instance unless immutability makes sharing safe and obvious.

### Good example

```java
@UtilityClass
public class MoneyFixtures {
    public Money tenEuros() {
        return new Money("EUR", new BigDecimal("10.00"));
    }
}
```

### Good example for a wider type

```java
@UtilityClass
public class CustomerFixtures {
    public Customer validCustomer() {
        return new Customer(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "Alice Example",
                "alice@example.test",
                true
        );
    }
}
```

### Canonical instance rules

Prefer names such as:

- `validCustomer()`
- `standardOrder()`
- `defaultRequestSpec()`
- `activeSubscription()`

Avoid names such as:

- `sample()`
- `create()`
- `dummy()`
- `object1()`

The name should communicate why this shape is useful.

## Factory methods

Factory methods are the default object-construction tool.

A factory method should create:

- a canonical object
- or a clearly named scenario variant

### Rules

When implementing factory methods:

1. Prefer a canonical base method first.
2. Add variant methods only for repeated scenario patterns.
3. Keep parameter lists short and focused.
4. Prefer semantic names over generic “with one field changed” names when possible.
5. Do not create many nearly identical methods for every field.

### Example

```java
@UtilityClass
public class OrderFixtures {

    public Order validOrder() {
        return new Order(
                UUID.fromString("22222222-2222-2222-2222-222222222222"),
                OrderStatus.NEW,
                List.of(new OrderLine("P-100", 2)),
                "customer-123"
        );
    }

    public Order cancelledOrder() {
        return new Order(
                UUID.fromString("22222222-2222-2222-2222-222222222223"),
                OrderStatus.CANCELLED,
                List.of(new OrderLine("P-100", 2)),
                "customer-123"
        );
    }

    public Order orderWithStatus(OrderStatus status) {
        final Order base = validOrder();
        return new Order(base.id(), status, base.lines(), base.customerRef());
    }
}
```

This pattern is appropriate when only a few recurrent variants exist.

## Targeted variant methods

A targeted variant method is useful when one customization is especially common.

This is preferable to a builder when:

- customization is narrow
- method names can remain meaningful
- a builder would mostly expose trivial field assignment

### Example

```java
public RequestSpec strictRequestSpec() {
    return new RequestSpec("input1", 1, true);
}

public RequestSpec requestSpecWithInput(String input) {
    return new RequestSpec(input, 1, true);
}
```

Use targeted variants sparingly.
If variant methods proliferate, move to a builder.

## Test builders

A test builder is appropriate when a type is wide, optional-rich, or frequently customized.

The builder exists for test readability, not to mirror production APIs blindly.

### Builder rules

When implementing a test builder:

1. Start from a valid canonical default state.
2. Provide fluent methods for meaningful fields.
3. Keep default values deterministic and realistic.
4. Use `build()` as the terminal operation.
5. Do not require the test to set irrelevant fields.
6. Do not expose every field unless it is useful.
7. Prefer domain terminology in method names.
8. Keep the builder mutable but confined to a single test flow.

### Example

```java
public final class CustomerBuilder {

    private UUID id = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private String name = "Alice Example";
    private String email = "alice@example.test";
    private boolean active = true;

    public CustomerBuilder id(UUID id) {
        this.id = id;
        return this;
    }

    public CustomerBuilder name(String name) {
        this.name = name;
        return this;
    }

    public CustomerBuilder email(String email) {
        this.email = email;
        return this;
    }

    public CustomerBuilder active(boolean active) {
        this.active = active;
        return this;
    }

    public Customer build() {
        return new Customer(id, name, email, active);
    }
}
```

Entry point:

```java
@UtilityClass
public class CustomerFixtures {

    public CustomerBuilder aCustomer() {
        return new CustomerBuilder();
    }
}
```

Usage:

```java
Customer customer = aCustomer()
.email("billing@example.test")
.active(false)
.build();
```

### Builder entrypoint naming

Good builder entrypoint names include:

- `aCustomer()`
- `anOrder()`
- `requestSpecBuilder()`

Pick one style and keep it consistent within the project.

## Builder defaults

The builder’s default state should itself represent a valid object.

That means:

- no placeholder invalid values unless explicitly intended
- no random identifiers
- no current time
- no nulls merely because production allows them
- no hidden dependencies on locale or timezone

A test builder should make the common valid case easy.

## Canonical constants and shared values

Shared constants are acceptable when they improve consistency and reduce noise.

Typical examples:

- fixed UUIDs
- fixed timestamps
- common customer references
- stable email addresses
- simple domain identifiers

### Example

```java
public static final UUID CUSTOMER_ID_ALICE =
UUID.fromString("11111111-1111-1111-1111-111111111111");

public static final Instant T0 =
Instant.parse("2024-01-01T00:00:00Z");
```

Use constants when:

- they are reused
- they improve readability
- they carry domain meaning

Avoid creating giant constant catalogs for hypothetical future reuse.

## Immutability and copying

For immutable production types, prefer reconstruction from known values or builder copies.

If the production type already supports copying or “with” methods, use them when they improve readability.

### Example

```java
public Order orderWithStatus(OrderStatus status) {
    return validOrder().withStatus(status);
}
```

If no copy support exists, reconstruct explicitly.

Do not add fixture-level mutation hacks to immutable objects.

## Mutable production types

For mutable production types, be careful with sharing.

Preferred rules:

- return a fresh instance from factory methods
- avoid shared mutable canonical instances
- keep builder-produced objects isolated per test
- do not let one test accidentally mutate another test’s setup

If the type is mutable, assume sharing is unsafe unless there is a compelling reason otherwise.

## Aggregates and object graphs

When constructing aggregates or graphs:

- provide a canonical valid aggregate first
- customize only the parts relevant to the scenario
- hide repetitive graph-wiring details
- keep important business differences visible in the test

### Example

```java
public Order validOrder() {
    return new Order(
            UUID.fromString("22222222-2222-2222-2222-222222222222"),
            OrderStatus.NEW,
            List.of(new OrderLine("P-100", 2)),
            "customer-123"
    );
}

public Order orderWithLines(List<OrderLine> lines) {
    final Order base = validOrder();
    return new Order(base.id(), base.status(), lines, base.customerRef());
}
```

Do not build giant “god factories” that hide all aggregate structure from the test.

## Nested builders and composition

Use nested builders only when the object graph genuinely requires them.

Prefer:

- small composable sub-fixtures
- or one builder with targeted helper methods

### Example

```java
Order order = anOrder()
        .withCustomer(validCustomer())
        .withLine(new OrderLine("P-100", 2))
        .build();
```

This is acceptable if nested composition improves clarity.
Do not introduce builder hierarchies merely for symmetry.

## Orthogonality to parameterized tests

This reference is intentionally separate from parameter converters and aggregators.

Use object factories/builders/canonical instances when:

- tests construct objects directly in Java code
- fixtures serve as reusable Given-phase building blocks

Use parameter converters or aggregators when:

- test data comes from `@CsvSource`, `@MethodSource`, or similar parameter sources
- the primary concern is decoding tabular or textual test input

Do not overload builders with CSV parsing responsibilities.

## What to avoid

Avoid the following:

- factories with long positional parameter lists
- builders that simply mirror every field without improving readability
- invalid defaults presented as normal defaults
- random UUIDs, `Instant.now()`, or other ambient runtime values
- generic method names like `create()` or `sample()`
- proliferating one-off variant methods for every single field
- giant utility classes that mix factories, assertions, fake services, and converters
- shared mutable canonical objects
- hiding domain-significant differences behind over-abstracted fixture APIs

## Javadoc requirements

Add Javadoc when the construction semantics are not obvious.

Document especially:

- what “valid” or “default” means
- what defaults are intentionally chosen
- whether returned objects are fresh or shared
- any invariant assumptions
- any scenario-specific meaning of variant methods

This is especially useful for:

- builders
- aggregate factories
- canonical instances with non-obvious business semantics

## Test requirements for fixture code

Reusable object factories and builders should themselves be tested when they contain
non-trivial logic.

Cover at least:

- canonical instance validity
- major variant methods
- builder defaults
- builder customization of representative fields
- absence of accidental state sharing
- handling of optional fields, if relevant

Do not assume fixture code is too simple to fail.

## Suggested structure

A typical structure is:

- `CustomerFixtures` for canonical factories and entrypoints
- `CustomerBuilder` for richer customization
- optional shared constants in the same fixture class or a small related constants class

Example:

```java
@UtilityClass
public class CustomerFixtures {

    public static final UUID CUSTOMER_ID_ALICE =
            UUID.fromString("11111111-1111-1111-1111-111111111111");

    public Customer validCustomer() {
        return new Customer(
                CUSTOMER_ID_ALICE,
                "Alice Example",
                "alice@example.test",
                true
        );
    }

    public CustomerBuilder aCustomer() {
        return new CustomerBuilder();
    }
}
```

## Summary

Choose the lightest object-construction support that keeps tests readable:

- canonical instance factory for the common valid case
- targeted variant methods for repeated narrow differences
- test builder for wider or frequently customized types
- direct construction in the test when abstraction would not pay off

The resulting test code should highlight scenario meaning, not construction mechanics.