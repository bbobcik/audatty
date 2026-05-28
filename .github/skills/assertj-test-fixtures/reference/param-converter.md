# Implementing parameter converters and aggregators for data-driven tests

When writing a parameterized test, prefer a style where the test logic is short
and the scenario data is compact, readable, and easy to extend.

Preferred pattern:

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    input1, 1
    input2, 2
    """)
void shouldXxx(String input, int expectedSuffix) {
    // test logic
}
```

The objective is a high "code+data vs. boilerplate" ratio:
- test data should be visible and easy to scan
- test method signatures should remain readable
- conversion logic should be reusable
- fixture plumbing should not dominate the test

For custom parameter types, first choose the appropriate JUnit mechanism:

- **Argument converter**:
  use when a single source cell should become a single target parameter

- **Argument aggregator**:
  use when a target parameter is naturally assembled from multiple CSV columns

- **Method source**:
  use when the textual representation in `@CsvSource` would become cryptic,
  heavily escaped, or substantially harder to read than Java code

Do not force everything into a converter. The chosen mechanism should minimize
ceremony while keeping the test data understandable.

## Decision rules

### Prefer an argument converter when

- one custom parameter is represented by one compact string token
- the textual format is stable and easy for humans to read
- parsing logic is simple and reusable
- the test table remains readable with the compact representation

Typical examples:
- custom identifier types
- money values like `EUR 12.50`
- sets or flags encoded in one cell
- domain-specific small value objects

### Prefer an argument aggregator when

- one logical test input consists of multiple CSV columns
- splitting the representation across columns is clearer than inventing a mini-language
- the target type is naturally a small composite object
- column-wise data is easier to scan and maintain

Typical examples:
- request objects with multiple fields
- input/output specifications
- domain scenarios with several orthogonal attributes

### Prefer `@MethodSource` when

- CSV escaping would become ugly
- the input contains long text, JSON, XML, regexes, or binary-like data
- setup logic is easier to express in Java than as a CSV mini-language
- the dataset requires programmatic generation

## General principles

Whether implementing a converter or an aggregator, follow these rules:

- keep the test signature clean
- keep the dataset readable
- use one canonical textual form whenever possible
- define null, empty, and blank semantics explicitly
- fail fast with precise diagnostic messages
- do not invent a clever grammar unless it clearly improves readability
- prefer deterministic parsing with no locale/timezone surprises
- add Javadoc to any reusable annotation
- add focused tests for the converter or aggregator itself

## Parameter converters

A reusable converter often consists of:

- an implementation of `org.junit.jupiter.params.converter.ArgumentConverter`
  or one of its more specific base classes
- optionally, a convenience annotation that wraps `@ConvertWith(...)`

The convenience annotation is recommended when:
- the converter is used repeatedly
- the annotation makes the test parameter easier to read
- annotation attributes help express conversion metadata

The convenience annotation is not mandatory for one-off use.

## When to use which converter base type

Choose the least powerful mechanism that fits:

- **`TypedArgumentConverter<S,T>`**
  when source and target types are fixed and no annotation metadata is needed

- **`SimpleArgumentConverter`**
  when conversion is simple and target-type-oriented

- **`ArgumentConverter`**
  when `ParameterContext` is needed, especially to inspect annotations
  or parameter metadata

Do not default to raw `ArgumentConverter` if a narrower base class is sufficient.

## Converter implementation rules

When implementing a converter:

1. Define a compact, human-readable textual grammar.
2. Prefer one canonical representation.
3. Define special tokens only when they truly improve the data table.
4. Define handling of:
    - `null`
    - empty string
    - blank string
    - malformed input
5. Throw `ArgumentConversionException` with messages that include:
    - the original source value
    - the expected grammar
    - the target type or parameter meaning
6. Keep the class top-level or `static` nested.
7. Keep parsing logic deterministic and side-effect free.
8. Do not hide major domain semantics behind opaque encodings.

## Convenience annotation rules

When adding a composed annotation over `@ConvertWith(...)`:

- give it a name that reflects the target meaning, not just the mechanism
- make it a marker annotation unless attributes materially improve clarity
- if attributes are needed, keep them minimal and domain-relevant
- document the supported input grammar in Javadoc
- include examples in Javadoc

The annotation should help the test read naturally.

## Example: compact converter for a custom identifier

This is a good converter use case:
one CSV cell contains one compact textual value.

**Annotation**

```java
package com.example.test.ids;

import org.junit.jupiter.params.converter.ConvertWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
@ConvertWith(CustomerIdConverter.class)
public @interface CustomerIdSpec {
}
```

**Converter**

```java
package com.example.test.ids;

import com.example.domain.CustomerId;
import org.junit.jupiter.params.converter.ArgumentConversionException;
import org.junit.jupiter.params.converter.SimpleArgumentConverter;

public final class CustomerIdConverter extends SimpleArgumentConverter {

    @Override
    protected Object convert(Object source, Class<?> targetType) throws ArgumentConversionException {
        if (source == null) {
            return null;
        }
        if (targetType != CustomerId.class) {
            throw new ArgumentConversionException("CustomerIdConverter supports only target type CustomerId but got " + targetType.getCanonicalName());
        }
        if (!(source instanceof String text)) {
            throw new ArgumentConversionException("CustomerIdConverter expects String source but got " + source.getClass().getCanonicalName());
        }
        final String spec = text.strip();
        if (spec.isEmpty()) {
            throw new ArgumentConversionException("CustomerId cannot be parsed from blank input; expected format: C-<digits>");
        }
        if (!spec.matches("C-\\d+")) {
            throw new ArgumentConversionException("Invalid CustomerId value '" + text + "'; expected format: C-<digits>");
        }
        return new CustomerId(spec);
    }
}
```

**Usage**

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    C-1001
    C-1002
    """)
void shouldAcceptCustomerId(@CustomerIdSpec CustomerId customerId) {
// test logic
}
```

This pattern is preferable when a single string token expresses the value clearly.

## Example: annotation-driven converter with metadata

Sometimes the conversion needs metadata from the annotation.
In that case, implementing raw `ArgumentConverter` is appropriate.

### Example: `EnumSet`

This example allows:
  - `*` for all constants
  - `-` for none
  - `A+B+C` for explicit inclusion
  - `~A+B` for all except listed values

**Annotation**

```java
package com.example.test.enums;

import org.junit.jupiter.params.converter.ConvertWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
@ConvertWith(EnumSetTestParamConverter.class)
public @interface EnumSetSpec {
    Class<? extends Enum<?>> value();
}
```

**Converter**

```java
package com.example.test.enums;

import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.params.converter.ArgumentConversionException;
import org.junit.jupiter.params.converter.ArgumentConverter;

import java.util.EnumSet;

public final class EnumSetTestParamConverter implements ArgumentConverter {

    @Override
    @SuppressWarnings({ "rawtypes", "unchecked" })
    public Object convert(Object source, ParameterContext context) throws ArgumentConversionException {
        final EnumSetSpec ann = context.findAnnotation(EnumSetSpec.class)
                .orElseThrow(() -> new ArgumentConversionException("Missing @EnumSetSpec annotation"));

        final Class enumClass = ann.value();
        if (enumClass == null || !enumClass.isEnum()) {
            throw new ArgumentConversionException("Invalid enum class declared in @EnumSetSpec");
        }
        if (source == null) {
            return null;
        }
        if (!(source instanceof String text)) {
            throw new ArgumentConversionException(
                    "EnumSet converter expects String source but got " + source.getClass().getCanonicalName());
        }
        final String raw = text.strip();
        if (raw.isEmpty()) {
            throw new ArgumentConversionException(
                    "Blank EnumSet specification is invalid; expected one of '*', '-', 'A+B', or '~A+B'");
        }
        if ("*".equals(raw)) {
            return EnumSet.allOf(enumClass);
        }
        if ("-".equals(raw)) {
            return EnumSet.noneOf(enumClass);
        }
        final boolean subtractive = raw.startsWith("~");
        final String spec = subtractive ? raw.substring(1) : raw;
        final EnumSet result = subtractive ? EnumSet.allOf(enumClass) : EnumSet.noneOf(enumClass);
        for (String part : spec.split("\\s*\\+\\s*")) {
            if (part.isBlank()) {
                throw new ArgumentConversionException("Malformed EnumSet specification '" + text + "'; empty element near '+'");
            }
            final Enum constant;
            try {
                constant = Enum.valueOf(enumClass, part);
            } catch (IllegalArgumentException ex) {
                throw new ArgumentConversionException("Invalid enum constant '" + part + "' in specification '" + text + "' for enum " + enumClass.getCanonicalName());
            }
            if (subtractive) {
                result.remove(constant);
            } else {
                result.add(constant);
            }
        }
        return result;
    }
}
```

**Usage**

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    *, true
    -, false
    READ+WRITE, true
    ~DELETE, true
    """)
void shouldParsePermissionSet(
        @EnumSetSpec(Permission.class) EnumSet<Permission> permissions,
        boolean expectedSomething
) {
// test logic
}
```

Notes:
- use raw `ArgumentConverter` here because annotation metadata is needed
- keep the grammar small and documented
- do not introduce many equivalent delimiters unless there is a strong reason

## Argument aggregation

Use aggregation when one target parameter should be assembled from multiple CSV columns.

This is often better than a converter because it preserves table structure.
Instead of encoding a whole object into one string cell, keep each logical field
in its own column.

This usually improves:
- scanability of the dataset
- maintainability of test data
- debuggability when a row fails
- ratio of useful data to fixture boilerplate

## Aggregator implementation rules

When implementing an aggregator:

1. Prefer one CSV column per logical field.
2. Keep column order stable and obvious.
3. Make the row layout easy to scan visually.
4. Use meaningful parameter names in the test method.
5. Fail with diagnostic messages that identify the problematic column or row shape.
6. Keep aggregation logic deterministic and side-effect free.
7. If the target type has many fields, consider whether `@MethodSource` is clearer.

## Aggregator choices

JUnit allows object aggregation from CSV-like sources. For reusable aggregation,
the most common pattern is:

- implement `ArgumentsAggregator`
- optionally wrap it in a convenience annotation via `@AggregateWith(...)`

Use a convenience annotation when it makes the test signature cleaner or when the
aggregator is reused repeatedly.

## Example: aggregating request specification from several columns

Suppose tests need a small request object with three fields.
Encoding it as one mini-language string would make the data table harder to read.
Aggregation is a better fit.

**Target type**

```java
package com.example.domain;

public record RequestSpec(
    String input,
    int expectedSuffix,
    boolean strictMode
) { }
```

**Annotation**

```java
package com.example.test.params;

import org.junit.jupiter.params.aggregator.AggregateWith;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
@AggregateWith(RequestSpecAggregator.class)
public @interface RequestSpecParam {
}
```

**Aggregator**

```java
package com.example.test.params;

import com.example.domain.RequestSpec;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.params.aggregator.ArgumentsAccessor;
import org.junit.jupiter.params.aggregator.ArgumentsAggregationException;
import org.junit.jupiter.params.aggregator.ArgumentsAggregator;

public final class RequestSpecAggregator implements ArgumentsAggregator {

    @Override
    public Object aggregateArguments(ArgumentsAccessor accessor, ParameterContext context) throws ArgumentsAggregationException {
        try {
            final String input = accessor.getString(0);
            final Integer expectedSuffix = accessor.getInteger(1);
            final Boolean strictMode = accessor.getBoolean(2);
            if (input == null || input.isBlank()) {
                throw new ArgumentsAggregationException("Column 0 'input' must not be blank");
            }
            if (expectedSuffix == null) {
                throw new ArgumentsAggregationException("Column 1 'expectedSuffix' must not be null");
            }
            if (strictMode == null) {
                throw new ArgumentsAggregationException("Column 2 'strictMode' must not be null");
            }
            return new RequestSpec(input, expectedSuffix, strictMode);
        } catch (ArgumentsAggregationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ArgumentsAggregationException("Failed to aggregate RequestSpec", ex);
        }
    }
}
```

**Usage**

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    input1, 1, true
    input2, 2, false
    """)
void shouldXxx(@RequestSpecParam RequestSpec spec) {
    // test logic
}
```

This is usually superior to a converter for multi-field objects because the data
remains column-oriented and therefore easier to read.

## Choosing between converter and aggregator

Use this rule of thumb:

- if one object can be represented naturally by one compact token, use a converter
- if one object needs multiple logical fields, use an aggregator
- if either solution starts looking like a parser project, use `@MethodSource`

### Good converter example

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    C-1001
    C-1002
    """)
void shouldLoadCustomer(@CustomerIdSpec CustomerId id) {
    // test logic
}
```

### Good aggregator example

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    input1, 1, true
    input2, 2, false
    """)
void shouldProcess(@RequestSpecParam RequestSpec spec) {
    // test logic
}
```

### Bad converter overuse example

```java
@ParameterizedTest
@CsvSource(textBlock = /* language=CSV */ """
    input=input1|suffix=1|strict=true
    input=input2|suffix=2|strict=false
    """)
void shouldProcess(@RequestSpecParam RequestSpec spec) {
    // test logic
}
```

The last example compresses multiple columns into one artificial mini-language.
Prefer aggregation unless the compact form is genuinely clearer.

## Documentation requirements

For every reusable converter or aggregator annotation, add Javadoc that includes:

- what target type it produces
- expected source format
- special tokens, if any
- null/empty semantics
- one or more concrete examples

The Javadoc should allow a test author to use the annotation correctly
without opening the implementation.

## Test requirements

Whenever a converter or aggregator is reusable, add focused tests for it.

Cover at least:

- valid canonical input
- whitespace handling, if supported
- null handling, if relevant
- malformed input
- invalid special tokens
- wrong enum names or invalid field values
- edge cases around empty values

Do not rely only on downstream parameterized tests to validate parsing logic.

## Anti-patterns

Avoid the following:

- using a converter when aggregation is clearer
- inventing a dense mini-language for multi-field objects
- supporting many equivalent delimiters without strong justification
- silently accepting malformed input
- ambiguous null/blank/empty behavior
- generic annotation names that do not express meaning
- overly broad parsers that accept many unrelated input types
- parsing logic with hidden time zone, locale, or randomness dependencies
- putting large amounts of business logic into test converters or aggregators

## Summary

Choose the mechanism that keeps data-driven tests dense in meaning and light in boilerplate:

- converter for one-cell-to-one-parameter
- aggregator for multi-column-to-one-parameter
- method source when textual encoding would become worse than Java

The final test should emphasize scenario data and business intent, not parsing ceremony.