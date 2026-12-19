# Show where generic types disagree on nullability

## Status

Proposed

## Context

In [#1822](https://github.com/uber/NullAway/issues/1822), a Java developer could reasonably suspect a false positive.
The examples below assume a `@NullMarked` class and the JSpecify JDK model.

```java
List<Object> copy(List<?> list) {
  List<Object> result = new ArrayList<>();
  result.addAll(list);
  return result;
}
```

[PR #1828](https://github.com/uber/NullAway/pull/1828) changes how NullAway explains the error at `result.addAll(list)`.

**Before**

```text
incompatible types: List<?> cannot be converted to Collection<? extends Object> (List<?> is a subtype of Collection<?>)
```

**After**

```text
incompatible nullability in wildcard upper bound for E of Collection: source has @Nullable Object where target requires Object
    source: List<?>
                 ^ implicit upper bound: @Nullable Object (from E of List)
    target: Collection<? extends Object>
                                 ^^^^^^
```

The old message explains why a list counts as a collection but leaves the reader to figure out why
`addAll` rejects it. The list may contain null elements, and `result` requires non-null elements.

- **The first line** identifies the conflicting bounds, `@Nullable Object` and `Object`, even if an IDE
  shows only the summary. It names `E of Collection` because the parameter type of `addAll` is a
  `Collection`, whose type parameter `E` represents its elements.
- **The source line** shows the caller's `List<?>`. The caret points to `?`, and the label explains
  where its hidden bound comes from. In the JSpecify JDK model, `List` declares `E extends @Nullable Object`.
- **The target line** shows what `addAll` expects for a destination of type `List<Object>`. The carets
  underline the explicit bound `Object` so the reader can compare it directly with the hidden bound above.

### Goals

These goals apply to assignments, arguments, and returns in JSpecify mode.

- **G1. Clarity for Java developers.** A developer should understand why a conversion fails, even in a
  deeply nested type, without knowing capture conversion or looking up the JDK model.
- **G2. Usefulness for coding agents.** An agent that sees only the first line in a build log should
  know which part of the type to investigate without assuming which declaration needs to change.
- **G3. Accuracy.** Every claim should hold in every case where it appears. When a more specific
  explanation could mislead the reader, prefer a less specific one that remains true.
- **G4. Consistency.** Once readers learn how to interpret one message, they should be able to read
  the next one the same way across assignments, arguments, returns, and levels of nesting.
- **G5. Performance.** Detailed diagnostics should add no work to successful checks. Explaining a
  failure should remain practical even when many type arguments share deeply nested bounds.
- **G6. Maintainability.** A change to the checker's compatibility rules should carry over to the
  explanation without requiring a second implementation of those rules.

## Decision

We will mark the parts of the source and target types that disagree on nullability and explain the
requirement at each reported position. To identify those positions, NullAway will rerun the same
compatibility check with recording enabled only after it decides to report an error.

### Rules

- **R1** (summary). Identify the first failing position and the two types compared there. Indicate omitted
  nesting and count any other differing positions.
- **R2** (type display). Keep `source` for the value supplied and `target` for the type the context requires.
  Mark visible differences. Give a path when the marks cannot locate a nested difference. For multiple
  differences, pair each listed path with its numbered marks and types.
- **R3** (explanation). State the relation the check required at the failing position. Distinguish equal
  nullness in invariant arguments from subtyping, whose direction reverses at each `? super` bound.
- **R4** (bound labels). Attribute a compared bound to a printed wildcard only when the declaration and
  substitutions confirm it. Otherwise describe what NullAway used or omit the attribution.
- **R5** (performance). Defer all work needed only for the diagnostic until a check fails and NullAway
  determines that it will report the error. When building the message, compare shared type pairs once
  per comparison context and render the written source type only once, even when showing its supertype too.
- **R6** (consistency with the checker). To explain a reported mismatch, rerun the same compatibility
  check once with recording enabled. Use the rejected comparisons from that pass to identify the failing
  positions. Only the first pass decides whether the types are compatible.

### Confirmation

The [diagnostic tests](../../nullaway/src/test/java/com/uber/nullaway/jspecify/mismatchmessage)
check summaries and numbering in `SummaryAndNumberingTests` (R1–R2), hidden positions in `CaretTests` and
`PathTests` (R2), lower bounds in `LowerBoundAndRawSourceTests` (R3) and subclass bounds in `NoteTests` (R4).

For R5, check that a successful comparison never requests a message and that suppression and exclusion
checks run before message construction. In the [generics tests](../../nullaway/src/test/java/com/uber/nullaway/generics),
`MismatchMessageWorkTests` checks that an excluded class builds no message and counts repeated comparisons.
`MismatchMessageRenderTests` counts renders of the source type. `TraversalCostTests` in the diagnostic tests
checks how often NullAway visits shared bounds and comparisons as nesting increases.

For R6, verify that `NullabilityMismatchMessage.build` uses the recorded comparisons and ignores the second
verdict. `CaretTests.caretSkipsATypeArgumentTheTargetAccepts` checks a `Map` whose keys and values both
differ from the target. Only the values violate the wildcard constraint.

### Justification

Earlier drafts used `found` and `required` in the type lines, then `source` and `target` in the notes.
One pair of names saves readers from mapping the terms back and forth (G4, R2). We kept `source has Object`
over `source may be Object` because the summary describes a type at a position, not a possible runtime value.

`List<String>` cannot stand in for `List<@Nullable String>` because the recipient could add null. Saying
that `String` cannot be assigned to `@Nullable String` would be false.

In a small trial on eight seeded Calcite cases, coding agents produced 22 fully correct fixes in 24 runs
with each format. On the `addAll` case they averaged 23 tool calls with the old message and 11 with an
early prototype. With three runs per format per case, this suggests where an explicit bound can save
investigation (G2, R4). It does not establish an improvement in fix accuracy.

An earlier formatter had its own copy of the compatibility rules. It applied the exact-match rule for
invariant type arguments to array elements and blamed differences the checker accepted. We accept the
cost of a second pass to keep the explanation accurate as the rules evolve (G3, G6). Only errors that
NullAway reports incur that cost (G5, R5–R6).

### Alternatives considered

The [first review](https://github.com/uber/NullAway/pull/1828#issuecomment-7227026783) and
[follow-up](https://github.com/uber/NullAway/pull/1828#issuecomment-7622065578) explored the following trade-offs.
The rejected messages below illustrate the proposals. Excerpts labeled **PR** come from the diagnostic tests.

#### A1. Describe the nullness difference without naming the position (R1)

```java
void check(Map<?, ?> m) {
  Map<? extends Object, ?> keys = m;
  Map<?, ? extends Object> values = m;
}
```

**Proposed first line for both assignments**

```text
incompatible nullability: the source wildcard bound allows null, but the target wildcard bound excludes it
```

A reader who sees only that line cannot tell which declaration to inspect. The first assignment constrains
`K of Map`, the second `V of Map`. Naming just the outer argument also loses information in a nested type.
`Within E of List` could refer to an array component, a nested argument or a wildcard bound.

#### A2. Let the carets replace the path everywhere (R1–R2)

```java
static class Box<T extends ArrayList<@Nullable String>> {}
void take(Box<? extends List<String>> b) {}
void test(Box<?> b) {
  take(b);
}
```

**PR excerpt without the path**

```text
    source: Box<?>
                ^ implicit upper bound: ArrayList<@Nullable String> (from T of Box)
    target: Box<? extends List<String>>
                               ^^^^^^
```

The source caret can only point to `?`. The bound itself is non-null. The mismatch is one level deeper,
in the element type. The PR adds the step that connects the source wildcard to the target element.

```text
    path: type argument for T of Box -> upper bound of wildcard -> type argument for E of List
```

Putting every step in every headline had the opposite problem. In `List<? super List<?>>`, the reader had
to walk past two occurrences of `E of List` to find the mismatch. The arrows also looked like conversions.

#### A3. Write the inferred bound inside the displayed Java type (R2, R4)

```java
static class Base<T extends @Nullable Object> {}
static class Sub<U extends String> extends Base<U> {}
void takeSub(List<? super Sub<?>> target) {}
void test(List<? super Base<? extends Object>> source) {
  takeSub(source);
}
```

**Rejected expansion**

```text
    target: List<? super Sub<? (extends @Nullable Object)>>
```

The parentheses introduce syntax a developer cannot write in Java. More seriously, the expansion gives
`Sub` the wrong bound. Its parameter `U` extends `String`. NullAway can use the bound from `Base` here
([#2206](https://github.com/uber/NullAway/issues/2206)). Even moving the same claim to a caret would be
misleading. The **PR** describes the check without attributing its choice to `Sub`.

```text
    target: List<? super Sub<?>>
                             ^
    note: for the marked ? in the target, NullAway uses the upper bound @Nullable Object.
```

JSpecify shorthand would introduce another ambiguity. The `?` in `Foo?` denotes nullability, while the
`?` in `Sub<?>` already denotes a wildcard.

#### A4. Explain every lower bound as input the receiver accepts (R3)

```java
static class Token<T extends @Nullable Object> {}
static class Slot<T extends @Nullable Object> {}
void take(Token<? super Slot<?>> t) {}
void test(Token<? super Slot<? extends Object>> t) {
  take(t);
}
```

**Rejected explanation**

```text
The target permits Slot<?> as input, but the source only guarantees it can accept Slot<? extends Object>.
```

For a list, the reader can picture a call to `add`. An empty `Token` offers no such operation.
Here accuracy (G3) takes priority over the familiar explanation (G1). The **PR** states the subtype
requirement that applies to both classes.

```text
    reason: the target's ? super bound Slot<?> must be a subtype of Slot<? extends Object>.
```

Replacing the headline with that reason can hide the inner mismatch, especially when another `? super`
reverses direction again. With safeguards and a trial 120-character limit, the shorter headline applied
to only 3 of 32 test diagnostics. We kept the reason separate.

#### A5. Recommend a declaration edit at the failing call

Suppose the `copy` method from the opening example has this caller.

```java
void copyNames(List<@Nullable String> names) {
  copy(names);
}
```

**Earlier prototype at `result.addAll(list)`**

```text
    possible fix: declare list as List<? extends Object>
```

The suggestion fixes `addAll` and moves the error to `copy(names)`. If the copy must preserve nulls,
both the local variable and the return type could be `List<@Nullable Object>`. If nulls violate the API
contract, the caller needs attention. The prototype tried conditional suggestions for both sides.
The failing call alone cannot settle that contract. [#2216](https://github.com/uber/NullAway/issues/2216)
tracks suggested edits separately.

## Consequences

A short summary can leave two nested occurrences indistinguishable until the reader opens the full message.
The formatter can also omit a useful origin when recovering it would require a second implementation of
substitution or supertype traversal. These limits keep the explanation tied to evidence from the check.

Stable error codes and links to longer explanations remain a separate
[proposal](https://github.com/uber/NullAway/issues/2242).
