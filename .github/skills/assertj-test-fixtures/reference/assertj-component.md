# Implementing reusable AssertJ components for Java tests

When writing assertions for domain-specific Java types, prefer the least heavyweight
AssertJ extension mechanism that keeps tests readable, modular, and diagnostic.

The objective is not to maximize custom fluent API surface.
The objective is to maximize clarity and reuse while keeping assertion code small.

Use this reference when deciding whether to introduce:

- plain built-in AssertJ assertions
- reusable `Condition<T>`
- small typed assertion accessors returning existing AssertJ assertion types
- a dedicated custom `AbstractAssert` subclass
- custom representation formatting

## Primary goal

Tests should remain dense in meaning and light in ceremony.

Prefer assertion code that:

- keeps the test body readable
- produces good failure diagnostics
- exposes domain intent
- avoids boilerplate wrappers around trivial built-in AssertJ features
- does not introduce a custom assertion type unless it materially improves the API

## Decision rules

Choose the least powerful mechanism that solves the problem well.

### Prefer plain built-in AssertJ assertions when

- the assertion is local to one test
- built-in AssertJ reads clearly enough
- there is no repeated domain-specific predicate
- the asserted type is already well covered by built-in assertion classes

Examples:

- `assertThat(actual.status()).isEqualTo(OK)`
- `assertThat(actual.headers()).contains(entry("A", "B"))`
- `assertThat(actual.uri()).hasHost("example.com")`

### Prefer `Condition<T>` when

- the same domain predicate is reused in multiple tests
- the predicate naturally applies to objects in filtering or collection assertions
- the predicate is boolean in nature
- a full custom assertion class would be too heavy

Typical examples:

- "has HTTP method GET"
- "contains additional header X:Y"
- "is enabled"
- "points to endpoint URI U"
- "represents a secure request"

`Condition` is especially useful when the same predicate should work in:

- `is(...)`
- `has(...)`
- `are(...)`
- iterable filtering and matching

### Prefer typed assertion accessors when

- the underlying field already has a strong built-in AssertJ assertion type
- exposing that field as a focused assertion improves diagnostics and readability
- the assertion logic itself is not domain-heavy

Typical examples:

- `AbstractStringAssert<?>` for a string property
- `AbstractIntegerAssert<?>` for an integer property
- `AbstractUriAssert<?>` for a URI property
- `ListAssert<...>` for a collection-valued property

This pattern works well when the field-level assertion remains mostly standard AssertJ.

### Prefer a custom `AbstractAssert` subclass when

- multiple domain assertions are repeatedly chained together
- the asserted type has domain semantics that deserve a dedicated fluent vocabulary
- a custom assertion can produce substantially better failure messages
- the test code would otherwise repeat several coordinated field checks
- `Condition` alone no longer gives enough structure

Typical examples:

- complex value objects
- aggregate status objects
- protocol/request descriptors with several coupled invariants
- result objects with multiple domain states

Do not create a custom `AbstractAssert` class merely to mirror getters one by one.

### Prefer custom representation only when

- failure messages for the domain type are consistently too noisy or unhelpful
- a concise domain-specific rendering materially improves many assertions
- the representation can be made stable and unsurprising

AssertJ supports custom representations globally, per assertion, and via SPI.
Global changes should be introduced cautiously because they affect all related failures.

## General principles

For all reusable AssertJ components:

- keep the API small
- use domain terminology
- optimize for failure readability, not just fluent elegance
- prefer deterministic messages
- avoid wrapping standard assertions without adding value
- ensure null behavior is clear
- keep helper names aligned with the asserted concept
- do not bury business logic in assertion helpers

## Naming conventions

Prefer names that reflect assertion purpose.

### Utility classes exposing reusable assertion helpers

Use names such as:

- `HttpServiceInvocationDescriptorAssertions`
- `RequestSpecConditions`
- `OrderResultAssertSupport`

Avoid naming these classes `...Fixtures` unless they also create fixture objects.
Assertion helpers are not fixtures.

### Condition factories

Use short, domain-oriented names:

- `httpMethod("POST")`
- `endpointUri("https://...")`
- `additionalHeader("X-Trace", "123")`
- `readTimeoutMs(5000)`

The method name should describe the asserted predicate.
It should assume that it will be typically wrapped in calls like `is(...)` or `has(...)`.

### Typed field assertion accessors

Prefer names ending with `Assert` when they return an AssertJ assertion object:

- `endpointUriAssert(actual)`
- `httpMethodAssert(actual)`
- `headersAssert(actual)`

The name should tell the reader that the method returns an assertion object, not a boolean.

### Custom assertion classes

Use conventional names:

- `HttpServiceInvocationDescriptorAssert`
- `OrderResultAssert`
- `SimulationOutputAssert`

Provide an obvious entrypoint:

- `assertThatDescriptor(actual)`
- `assertThatOrderResult(actual)`

## Conditions

`Condition<T>` is the preferred reusable mechanism when the assertion is fundamentally
a named predicate over a domain object.

Use `Condition` when:

- the predicate is stable and reusable
- the name of the predicate is meaningful
- the failure text can be expressed succinctly

### Condition rules

When implementing a `Condition<T>` factory:

1. Keep the predicate focused on one concept.
2. Use a failure description that reads naturally.
3. Include significant parameter values in the description.
4. Make null semantics explicit.
5. Avoid side effects.
6. Avoid deep hidden logic.

### Good examples

```java
public Condition<HttpServiceInvocationDescriptor> httpMethod(String expectedMethod) {
    return new Condition<>(
        desc -> desc != null && Objects.equals(desc.httpMethod(), expectedMethod),
        "HTTP method '%s'",
        expectedMethod
    );
}

public Condition<HttpServiceInvocationDescriptor> endpointUri(String expectedUriSpec) {
    final URI expectedUri = URI.create(expectedUriSpec);
    return new Condition<>(
        desc -> desc != null && Objects.equals(desc.endpointUri(), expectedUri),
        "endpoint URI %s",
        expectedUri
    );
}
```

### Notes

- prefer null-safe predicates unless null should fail loudly by design
- keep descriptions concise but specific
- one `Condition` should represent one idea

## Typed assertion accessors

When a domain object exposes fields that already map well to built-in AssertJ assertions,
it is often enough to provide accessors returning those built-in assertion types.

This is a good middle ground between:

- raw chained field access in every test
- a heavyweight custom assertion class

### Rules

When implementing a typed accessor:

1. Return the most specific built-in AssertJ assertion type practical.
2. Add a domain-specific description with `describedAs(...)` when it improves failures.
3. Keep the method name explicit.
4. Do not add accessors for every trivial field unless they are actually used.

### Example

```java
public AbstractUriAssert<?> endpointUriAssert(HttpServiceInvocationDescriptor actual) {
    return Assertions.assertThat(actual.endpointUri()).describedAs("endpoint URI");
}

public AbstractStringAssert<?> httpMethodAssert(HttpServiceInvocationDescriptor actual) {
    return Assertions.assertThat(actual.httpMethod()).describedAs("HTTP method");
}

public ListAssert<Map.Entry<String, String>> additionalHeadersAssert(HttpServiceInvocationDescriptor actual) {
    return Assertions.assertThat(actual.additionalHeaders()).describedAs("additional headers");
}
```

This pattern is especially useful when the domain type is simple enough that a dedicated
custom assertion class would mostly delegate to built-in AssertJ types.

## Custom `AbstractAssert` subclasses

Introduce a custom assertion class only when it provides meaningful structure.

AssertJ supports custom domain assertions through user-defined assertion classes,
commonly based on `AbstractAssert`. If many such assertions are needed, AssertJ also provides
a generator that can produce a baseline set from domain classes, after which they can be enriched manually.

### Introduce a custom assertion class when

- several domain checks are commonly chained
- the type has its own assertion vocabulary
- repeated checks would otherwise sprawl across tests
- the assertion can report better domain-specific failures than generic recursive comparison

### Do not introduce one when

- it only forwards getter-by-getter to built-in assertions
- `Condition` plus a few field accessors already solve the problem
- the type is tested only occasionally
- the fluent API would become large but shallow

### Skeleton

```java
public final class HttpServiceInvocationDescriptorAssert
extends AbstractAssert<HttpServiceInvocationDescriptorAssert, HttpServiceInvocationDescriptor> {

    public HttpServiceInvocationDescriptorAssert(HttpServiceInvocationDescriptor actual) {
        super(actual, HttpServiceInvocationDescriptorAssert.class);
    }

    public static HttpServiceInvocationDescriptorAssert assertThatDescriptor(
            HttpServiceInvocationDescriptor actual) {
        return new HttpServiceInvocationDescriptorAssert(actual);
    }

    public HttpServiceInvocationDescriptorAssert hasHttpMethod(String expectedMethod) {
        isNotNull();
        if (!Objects.equals(actual.httpMethod(), expectedMethod)) {
            failWithMessage(
                    "Expected HTTP method to be <%s> but was <%s>",
                    expectedMethod,
                    actual.httpMethod());
        }
        return this;
    }

    public HttpServiceInvocationDescriptorAssert hasEndpointUri(String expectedUriSpec) {
        isNotNull();
        final URI expectedUri = URI.create(expectedUriSpec);
        if (!Objects.equals(actual.endpointUri(), expectedUri)) {
            failWithMessage(
                    "Expected endpoint URI to be <%s> but was <%s>",
                    expectedUri,
                    actual.endpointUri());
        }
        return this;
    }

    public HttpServiceInvocationDescriptorAssert hasAdditionalHeader(String name, String value) {
        isNotNull();
        final boolean found = actual.additionalHeaders().stream()
                .anyMatch(e -> Objects.equals(e.getKey(), name) && Objects.equals(e.getValue(), value));
        if (!found) {
            failWithMessage(
                    "Expected additional headers to contain <%s: %s> but they were <%s>",
                    name,
                    value,
                    actual.additionalHeaders());
        }
        return this;
    }
}
```

### Use custom assertions for grouped domain intent

A dedicated custom assertion class is strongest when a test reads like:

```java
HttpServiceInvocationDescriptorAssert.assertThatDescriptor(actual)
    .hasHttpMethod("POST")
    .hasEndpointUri("https://example.test/api")
    .hasAdditionalHeader("X-Trace", "abc");
```

That is worthwhile only if the style is reused enough to justify the type.

## Comparison-based alternatives

Before introducing custom assertions, consider whether built-in AssertJ features already solve the problem cleanly.

Examples:

- `extracting(...)`
- `returns(...)`
- `satisfies(...)`
- `usingRecursiveComparison()`
- comparator-based assertions
- iterable assertions with filtering

Custom assertion components should fill gaps, not replace idiomatic built-in usage.
AssertJ already offers rich support for extraction, recursive comparison, comparators, conditions, and custom
representations.

## Representation

AssertJ error messages rely on a `Representation`.
Custom representations can be applied:

- globally,
- per assertion,
- or via SPI registration. :contentReference[oaicite:4]{index=4}

### Rules for representation customization

1. Prefer concise representations for noisy domain types.
2. Keep representations stable and deterministic.
3. Avoid surprising truncation or omission of critical fields.
4. Prefer per-assertion representation if only a few assertions benefit.
5. Use global registration only when it improves the whole test suite consistently.

### Guidance for `StandardRepresentation.registerFormatterForType(...)`

This is a powerful shortcut, but use it carefully.

Prefer it when:

- the type appears frequently in failures
- the concise rendering is obviously better
- the registration scope is controlled and intentional

Avoid hidden global side effects in unrelated helper classes.
If the formatter is important for many tests, prefer a dedicated assertion-support
module or explicit representation setup.

### Example

```java
static {
    StandardRepresentation.registerFormatterForType(
        HttpServiceInvocationDescriptor.class,
        desc -> String.format("[%s %s]", desc.httpMethod(), desc.endpointUri()));
    }
```

This is acceptable only if the whole test suite benefits from this rendering.

## Soft assertions support

If custom assertion classes are introduced and the project uses soft assertions,
provide a project-specific `SoftAssertions` extension that exposes them.
AssertJ’s custom-assertions guidance explicitly describes extending `SoftAssertions`
with typed entry points for custom assertion classes.

### Example

```java
public class ProjectSoftAssertions extends SoftAssertions {

    public HttpServiceInvocationDescriptorAssert assertThat(HttpServiceInvocationDescriptor actual) {
        return proxy(
                HttpServiceInvocationDescriptorAssert.class,
                HttpServiceInvocationDescriptor.class,
                actual);
    }
}
```

Add this only if soft assertions are actually used in the project.

## Javadoc requirements

For reusable assertion components, add Javadoc when the method name alone is not enough.

Document:

- what the component asserts
- important null semantics
- whether missing values are treated as failure or absence
- any special interpretation of parameters

This is especially important for:

- `Condition` factories
- custom assertion classes
- representation hooks with non-obvious behavior

## Test requirements

Reusable assertion components should themselves be tested.

Cover at least:

- success case
- expected failure case
- null behavior
- edge cases around absent values
- message quality for representative failures

If a helper changes assertion descriptions or representations, test the failure output
at least at a coarse level when practical.

## Review of the example style

The example style is generally good and should be preserved with a few adjustments:

- rename the class from `...Fixture` to `...Assertions` or `...AssertSupport`
- keep `Condition` factories for reusable named predicates
- keep typed field assertion accessors for built-in types
- introduce a dedicated custom assertion class only if test code begins to repeat coordinated multi-field checks
- treat global representation registration as a deliberate suite-level decision, not a casual helper side effect

A better-aligned name for the example class would be:

```java
@UtilityClass
public class HttpServiceInvocationDescriptorAssertions {
    // helper methods
}
```

## Anti-patterns

Avoid the following:

- creating a custom `AbstractAssert` subclass for every data class by default
- naming assertion helpers as fixtures
- wrapping trivial one-line built-in assertions without improving diagnostics
- using `Condition` for complex multi-step logic that deserves a dedicated assertion method
- introducing ambient global representation changes in obscure places
- making helper names generic, such as `field1()` or `property()`
- hiding null-sensitive behavior
- duplicating production logic inside assertion components
- using custom assertions where `usingRecursiveComparison()` or extraction is clearer

## Summary

Choose the lightest AssertJ extension mechanism that keeps tests expressive:

- plain built-in assertions first
- `Condition<T>` for reusable named predicates
- typed field assertion accessors for built-in assertion classes
- custom `AbstractAssert` subclasses only when they add real domain structure
- custom representation only when it materially improves failures

The final assertion style should emphasize business intent and diagnostic quality,
not framework ornament.