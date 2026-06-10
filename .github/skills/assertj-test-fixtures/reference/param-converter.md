# Parameter Converters And Aggregators

Use converters and aggregators only when raw CSV values should become richer test values without making the test body noisy.

## Choose

- Direct scalar parameters: table is already readable.
- Converter: one source cell maps to one richer parameter.
- Aggregator: several columns form one parameter object.
- `@MethodSource`: cases are complex, nested, behavior-bearing, or assertion-specific.

## Converter Rules

- Use one canonical text form.
- Keep parsing strict and deterministic.
- Define blank, null, and special values deliberately.
- Throw `ArgumentConversionException` with input and target context.
- Keep converters top-level or `static` nested.
- Add a composed annotation only when it improves the test signature.
- Test converters directly.

## Aggregator Rules

- Prefer one CSV column per logical field.
- Keep target objects small and scenario-named.
- Validate required columns with clear messages.
- Document column order near the test.
- Switch to `@MethodSource` before the row becomes a mini-language.

## Avoid

- Encodings that need a glossary.
- Per-case branches in the test body.
- Hidden defaults that affect the scenario.
- Many accepted spellings without a strong reason.
- Reusing a converter across unrelated domains because text shapes match.
