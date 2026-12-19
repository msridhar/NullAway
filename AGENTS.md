# Testing

To run only the tests for the main NullAway module, run `./gradlew :nullaway:test`. Run _only_ these tests unless you
are specifically asked to run a test in a different module. If you want to run a single
test class or method within that module, you can use the `--tests` flag. For example, to run all tests in the
`com.uber.nullaway.NullAwayTest` class, you would run:

```bash
./gradlew :nullaway:test --tests "com.uber.nullaway.NullAwayTest"
```

Do _not_ try to run multiple Gradle build commands in parallel; it is not supported and often leads to a failure.

Generally, whenever you run a test suite, it's best to also check that `./gradlew :nullaway:buildWithNullAway`
also passes; that runs NullAway checking on itself.  You don't need to run this after every targeted test run.

When you write `CompilationTestHelper` tests, assume Error Prone reports every mismatched line at once rather than
stopping at the first.  Put the cases of one rule, those that report an error and those that do not, in one source file,
with one method per case named for what it checks.

# Code coverage and mutation testing

The cribro plugin, applied in `settings.gradle`, adds diff coverage to `test` and a `pitestDiff` task to every Java
project.  `./gradlew -q cribro` lists its other `-Pcribro.*` properties.

`./gradlew :nullaway:test` ends with the changed lines and branches the run did not cover.  A run filtered with
`--tests` reflects only the tests it ran, so run the module's full suite before treating uncovered code as a missing
test.  For stacked PRs, set `-Pcribro.diffBase=<ref>` to the parent PR or commit so only the current layer is measured;
the same property sets the base for mutation testing.

If an uncovered line is intentionally unreachable or not worth testing, acknowledge the reviewed exception with
`// diff-coverage: ignore -- <reason>`; it remains counted as uncovered but is removed from the actionable list.

After you add or change tests for a change to `<module>/src/main`, run
`./gradlew :<module>:pitestDiff -Pcribro.pitestTargetTests=<test classes>` and act on the mutants it reports; it is not
part of `test`.  PIT runs only the tests of the module whose code it mutates, so for a change to `nullaway/src/main`
name test classes under `nullaway/src/test`.

If no caller can observe a live mutant, mark it on its line with `// mutant: equivalent <id> -- <reason>`, where `<id>`
is the text in brackets after the mutant in the `pitestDiff` report, such as `MathMutator#2`, and say so in the PR.
A line marked `// diff-coverage: ignore` needs no such marker: `pitestDiff` lists its live mutants apart.  Run
`./gradlew -q cribro` before your first measurement in a task: it explains both reports and the marker syntax.

# Third-party projects in CI

When a `Build <project> with snapshot` CI job fails, read `.github/third-party/README.md`.

# Changelog

Our `CHANGELOG.md` file should be formatted as follows:

* Link to PRs just via their number, e.g. `#1234`, not a full GitHub URL
* Don't credit `@msridhar` in changelog entries, but credit all other contributors
* Under maintenance, list sub-bullets with a `-` rather than a `*`

# Performance

NullAway must not repeat work on the same input once per lookup, nesting level, or link of a chain when its cost grows
with the code it checks or the types that code uses, such as a method's dataflow, an inference over a call chain, or a
walk of a bound graph (#1327, #1896 still open); compute it once and pass it down, or cache it.
`DataFlow.CfgParams` keys a dataflow run on the path to the code being analyzed: by leaf for constructors, initializer
blocks, and field initializers (#2079), and by `TreePath` identity for other methods, lambdas, and anonymous-class
methods (on purpose for lambdas, see its Javadoc). So a new `TreePath` whose leaf is such a method or lambda reruns it,
even when appended to the scanner's path, and so does a path rebuilt with `TreePath.getPath(CompilationUnitTree, Tree)`.
A path to an expression reuses the run keyed on the path `NullabilityUtil.findEnclosingMethodOrLambdaOrInitializer`
returns for it, so it reruns only when that path is a new key. Some existing sites need the rerun and some do not;
#2137 lists those measured so far. Flag a diff that adds a rerun on the same input or reaches a redundant site more
often. Bounds can form cycles (`S extends Settings<? extends S>`, #1760), and inference can return to a `var`
initializer from a later use of the local (#2090), so recursion along bounds or through inference stops at, or cannot
reach, a question already in progress. A fix for repeated work gets a test that fails without it: a timeout for
exponential growth, a count of the repeated work otherwise; a fix for a cycle gets a test that overflows the stack
without it. A new cache or cycle guard also needs a test that shows it hits, because javac and capture conversion create
new `Type` objects for the same type and `TreePath` has no `equals`.

# JSpecify mode

When a change, a test, or a review finding depends on JSpecify-mode semantics, consult the
[JSpecify specification](https://jspecify.dev/docs/spec/) or `docs/docs/spec.md` in a checkout of `jspecify/jspecify`.
The spec takes precedence over the Javadoc of NullAway options and over existing behavior.

NullAway targets the spec's some-world rules for `UNSPECIFIED` (#2177).  Missing checks for unmarked code are gaps that
#2177 tracks.  Apply the spec to explicit `@Nullable` and `@NonNull` annotations in unmarked code, including nested
ones.  JSpecify mode always enables `AcknowledgeRestrictiveAnnotations`.

NullAway deliberately differs from the spec for `Void`: callers may pass `null` for a `Void` parameter, and a method
that returns `Void` may return `null`.

NullAway configuration, such as `AnnotatedPackages` and library models, can decide which code is marked and the nullness
of library types; that configuration lies outside the spec.

# Diagnostic messages

A diagnostic message may be less specific than it could be, but never false.  This governs the text of an error, not
whether NullAway reports it.  When a review or a bug report finds a defect in message text, decide by the kind of
defect, not by how rare the input looks, since code generators and large codebases produce generic types that look
contrived:

* A statement the message gets wrong, such as a type, a bound, a position, or a reason, is fixed.  Where making it
  right would need the machinery the next item rules out, remove the claim or replace it with a weaker true one.
* A message that is right but less specific, such as an approximate count of differing positions, a missing note, or a
  label without its origin, is made more specific only where the fix uses what the checker or javac already computes.
  Where it needs a second implementation of type machinery in the message code, such as its own substitution,
  supertype walk, or type comparison, keep the coarser text, or pin the gap in a test that names the issue tracking it.
* Work that grows with the input falls under the Performance section, whatever the shape of the input.

# Coding style

Do not add top-level `@Nullable` annotations on local variables.  NullAway infers the nullability of local variables and
ignores these explicit annotations.

Whenever you add a non-trivial method, add Javadoc, even if it's a private method.  JUnit test methods do not require Javadoc.

You do _not_ need to run `./gradlew spotlessJavaCheck` to check formatting.  We have a pre-commit hook that
automatically formats code before it is committed.


## Commit messages

Always end commit messages, including drafts, with `Assisted-by: <tool> (<model-id>)`, never `Co-Authored-By:`.
Keep existing trailers and add yours when amending someone else's commit.

# Explaining NullAway behavior

When explaining NullAway behavior, if a short Java example is clearer than prose, show the code with the
relevant diagnostic or outcome, then explain why.  When several expressions have different outcomes, mark each
outcome in a short comment next to its expression.  When comparing outcomes, reuse the input where possible.
Quote only verified diagnostics and label predictions.

# Pull requests

Pull requests are squash-merged: the description becomes the body of the single commit that lands on the target branch,
so write it as the commit message for all the changes in the PR.  Headlines are imperative and in sentence case, with no
Conventional Commits prefix and no trailing period, e.g. `Preserve nested nullness in enhanced for var types`; the squash
merge appends the PR number.
