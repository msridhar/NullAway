/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.uber.nullaway.generics;

import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Joiner;
import com.google.common.base.Verify;
import com.google.common.collect.Iterables;
import com.google.errorprone.VisitorState;
import com.google.errorprone.util.ASTHelpers;
import com.sun.tools.javac.code.BoundKind;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.Types;
import com.sun.tools.javac.util.ListBuffer;
import com.uber.nullaway.Config;
import com.uber.nullaway.handlers.Handler;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Renders the diagnostic for a pseudo-assignment whose source type does not have the nullness its
 * target type requires.
 *
 * <p>For {@code take(m)} with {@code m} a {@code Map<?, String>} and {@code take} requiring {@code
 * Map<? extends Object, String>}, the text reads:
 *
 * <pre>
 * incompatible nullability in wildcard upper bound for K of Map: source has @Nullable Object where target requires Object
 *     source: Map&lt;?, String&gt;
 *                 ^ implicit upper bound: @Nullable Object (from K of Map)
 *     target: Map&lt;? extends Object, String&gt;
 *                           ^^^^^^
 * </pre>
 *
 * <p>The message is built from the positions the check itself rejected, which {@link
 * NullabilityMismatches} records while {@link CheckIdenticalNullabilityVisitor} runs, and this
 * class decides what a reader is told about them. The rules below are the contract every such
 * message follows, and a new reporter that reaches this class inherits them; a reporter that builds
 * its own message text is not bound by them.
 *
 * <h2>The vocabulary</h2>
 *
 * <p>Each line opens with a key that means the same thing wherever it appears: {@code source} is
 * the source type, {@code source supertype} the supertype of it the check compared, {@code target}
 * the target type, {@code path} where in the type one difference sits, {@code reason} why a lower
 * bound reverses the subtype check, and {@code note} a fact about a type that its printed form does
 * not show. Where the target's {@code ? super} bound and the source's type argument are one type,
 * differ only in the target's top-level {@code @Nullable}, and the source's is not a type variable,
 * the reason says that the target's {@code ? super} requires a type argument that allows null.
 * Where the target line has no caret because the check compared a supertype view of a non-null
 * target lower bound, a note gives that view, as {@code Fixed extends Base<@Nullable String>.} Java
 * constructs are named in the terms of the JLS, as {@code type argument for K of Map}, {@code upper
 * bound of wildcard}, and {@code component type}, and nullness in those of JSpecify. Where there
 * are several differences, each gets a numbered entry with its own {@code path}, {@code source},
 * and {@code target}, five at most, and {@code and N more differing positions, not listed} counts
 * the rest. The keys of the type lines are padded to one width, so the types of one message start
 * in the same column.
 *
 * <h2>The first line</h2>
 *
 * <p>It stands alone, since a tool may show only that line: {@code incompatible nullability in},
 * the innermost position of the first difference, a count of any other differing positions, and
 * then the two nodes there. It states the two nodes rather than calling the source unassignable to
 * the target, because the difference runs both ways: a type argument the source states outright has
 * to match, so {@code String} fails against {@code @Nullable String} as surely as the reverse. That
 * direction is the one a reader can misread as a false subtype claim, since every {@code String} is
 * a {@code @Nullable String}, so there the line says first that a non-wildcard type argument or
 * array component must have the same nullability in source and target. Each descent into a {@code ?
 * super} bound reverses the direction of subtyping. Where the check requires the source node to be
 * a supertype of the target node, the target side reads {@code a supertype of} the target node. An
 * invariant comparison still requires equal nullness, and a second lower-bound descent restores the
 * original subtype direction. The first listed difference under each outer {@code ? super}
 * comparison gives the input types it compares, even when the difference itself lies inside an
 * invariant type argument.
 *
 * <p>A wildcard bound names the type parameter of the immediately enclosing argument. The word
 * {@code nested} means the first line omits earlier steps. A single difference needs the full
 * {@code path} only when the carets leave that location unclear. A label on a bare {@code ?}
 * identifies the bound itself, but cannot locate a difference inside it. Numbered entries always
 * give the full path.
 *
 * <h2>The caret</h2>
 *
 * <p>A caret marks the smallest node whose nullness differs, {@code @Nullable String} rather than
 * the {@code Collection<@Nullable String>} around it, and it marks that node in both printed types.
 * The check compares the source viewed as the target's class, which is the source's own class or a
 * supertype of it, and the source caret goes into the type the reader wrote. Where the view is the
 * source's own class, the caret goes at the same position. Where the view is a supertype, it goes
 * only under a node the substitution carried over from the written type. Viewing an {@code
 * ArrayList<@Nullable String>} as a {@code List} carries the {@code @Nullable String} over; for
 * {@code class Sub extends Base<List<@Nullable String>>}, viewing a {@code Sub} as a {@code Base}
 * rebuilds the {@code List<@Nullable String>} from the declaration of {@code Sub}, which the
 * written type does not hold. A {@code source supertype} line appears when the listed positions
 * without written-source carets share a single top-level view and that view can mark at least one
 * of them. A node in the written type keeps its caret on the {@code source} line. Separate views,
 * such as the views for different components of an intersection, are represented by their numbered
 * paths. A node from a view below the root, as for an element of {@code List<Sub>}, has no source
 * caret unless the written type holds it. Two differences below one printed node share its caret,
 * numbered for each. A caret marks a captured wildcard or intersection as one node. Numbers follow
 * the order of the entries. A higher number can appear before a lower number on any type line.
 * Where a marked node holds another marked node, as where a supertype view puts one type argument
 * of the source at two positions, each node gets its own caret run, on one row per level of nesting
 * with the outermost row first, and its number in a row below its run. A number starts under the
 * first column of its run, and where it would run into the number before it, it goes on another row
 * below, still above the carets of the next level.
 *
 * <p>A single bare wildcard of an unnumbered message carries a label, {@code implicit upper bound:
 * B (from T of C)}, when the declared bound of the type parameter at its position on the printed
 * type agrees with the comparison. Other wildcards get a note of the same content, {@code the
 * marked ? in the source has implicit upper bound B (from T of C).}, with {@code (from T of C)}
 * only where the declared bound agrees. Both sides follow that rule. Each distinct explanation
 * appears once per marked position. A bound that still contains a compiler capture gets no label or
 * note. A target bound the declaration does not confirm, such as one taken from a supertype whose
 * type parameter the printed class declares with another bound, gets a note that claims only what
 * the check used: {@code for the marked ? in the target, NullAway uses the upper bound B.}
 *
 * <p>Labels and notes substitute concrete arguments of the printed class and its enclosing types. A
 * wildcard or capture keeps its formal name where the comparison establishes the correspondence,
 * and a note such as {@code X is the first type argument of Box.} gives the position of each formal
 * a declared bound prints other than its own type parameter.
 *
 * <p>A note explains why the bound is {@code @Nullable} when the class of the compared type
 * parameter is unannotated and three conditions hold. The types differ at the bound itself, not
 * below it. The compared bound is {@code @Nullable} solely through NullAway's default for
 * unannotated code, which it loses where capture conversion replaces it with a type argument, as
 * for {@code B extends A}. The bound of the type parameter the note names is {@code @Nullable} the
 * same way. A bound with a nullness annotation of its own gets no such ending.
 *
 * <p>Where the wildcard is marked on neither printed type, as below the root of a supertype view, a
 * note can state the printable bound without attributing it to a declaration.
 *
 * <p>The check takes the wildcard's bound from the type parameter at its position in the class the
 * check compared there, which is the class the target type names, not the class that holds the
 * wildcard on the printed type (#2206). For {@code Base<U extends @Nullable Object>} and {@code
 * SubL<T extends List<String>> extends Base<T>}, a {@code SubL<?>} compared with {@code Base<?
 * extends List<String>>} takes the {@code @Nullable Object} bound of {@code U}, while {@code T}
 * declares {@code List<String>}. A note would attribute the compared bound to the wildcard's own
 * type parameter, so there is a note only where its declared bound denotes the same type with the
 * same nullness at every position after substituting type arguments. A subtype with the same
 * nullness, such as {@code @Nullable List<String>} for {@code @Nullable Object}, gets no note. This
 * holds for a written and a captured wildcard alike. A note for a captured wildcard states the
 * upper bound the check compared, and names a type parameter only where the caret's position on a
 * printed type is the one the capture instantiates. In {@code Map<capture of ?, capture of ?>},
 * from a {@code List<?>} passed to {@code <T> Map<T, T> duplicate(List<T>)}, each capture
 * instantiates {@code E} of {@code List} while the caret's step is {@code K} or {@code V} of {@code
 * Map}, so the note names no type parameter. The note requires every capture in the bound to be
 * printable as a type parameter. When a bound remains hidden, the path can supply the location that
 * the caret alone cannot show.
 */
final class NullabilityMismatchMessage {

  private final GenericsChecks checks;
  private final Config config;
  private final Handler handler;
  private final VisitorState state;

  NullabilityMismatchMessage(
      GenericsChecks checks, Config config, Handler handler, VisitorState state) {
    this.checks = checks;
    this.config = config;
    this.handler = handler;
    this.state = state;
  }

  /** Maximum number of differences with a detailed path and type pair. */
  private static final int MAX_LISTED_MISMATCHES = 5;

  /**
   * The key of the line that prints the source type, and of the source node in a numbered entry.
   */
  private static final String SOURCE_LABEL = "source";

  /** The key of the line that prints the supertype of the source type the check compared. */
  private static final String SOURCE_SUPERTYPE_LABEL = "source supertype";

  /**
   * The key of the line that prints the target type, and of the target node in a numbered entry.
   */
  private static final String TARGET_LABEL = "target";

  /**
   * The width the keys of the type lines are padded to where no viewed source is printed: the
   * length of {@link #SOURCE_LABEL} and {@link #TARGET_LABEL}, which is the same.
   */
  private static final int TYPE_LABEL_WIDTH = SOURCE_LABEL.length();

  /**
   * Called each time {@link #build} starts, or {@code null} where nobody listens. A test sets it to
   * count the messages built, since building one reruns the nullability check over both types.
   */
  @VisibleForTesting static volatile @Nullable Runnable buildListener;

  @VisibleForTesting static volatile @Nullable BiConsumer<Type, Type> boundPairListener;
  @VisibleForTesting static volatile @Nullable Consumer<Symbol.TypeSymbol> projectionListener;

  /** Receives the label of each marked type row the renderer builds. */
  @VisibleForTesting static volatile @Nullable Consumer<String> markedTypeListener;

  /** Receives the holder once for each argument visited during substitution. */
  @VisibleForTesting static volatile @Nullable Consumer<Type> argumentListener;

  /**
   * Returns the one-line message reported where {@link #build} throws. It names both types, so the
   * reader still sees the mismatch, and asks for a report with the failure it quotes.
   *
   * @param targetType the type the pseudo-assignment assigns to
   * @param sourceType the type of the value assigned
   * @param failure what {@link #build} threw; the message quotes it on one line with its first
   *     frame in NullAway's code, so a report locates the failure
   * @param state the visitor state the types are printed with
   * @param config the configuration that decides which annotations print as nullness
   */
  static String fallback(
      Type targetType, Type sourceType, Throwable failure, VisitorState state, Config config) {
    String quoted = failure.toString().replaceAll("\\R", " ") + thrower(failure.getStackTrace());
    return String.format(
        "incompatible types: %s cannot be converted to %s. NullAway could not build the detailed"
            + " message (%s). Report this NullAway bug with the code that triggers it at"
            + " https://github.com/uber/NullAway/issues.",
        printedForFallback(sourceType, state, config),
        printedForFallback(targetType, state, config),
        quoted);
  }

  /**
   * Prints {@code type} as the marked type lines do, so the text does not depend on the javac
   * version, or as javac prints it where the printer fails too, since the fallback must not throw.
   */
  private static String printedForFallback(Type type, VisitorState state, Config config) {
    try {
      return new GenericTypePrettyPrintingVisitor(state, List.of(), config).print(type);
    } catch (RuntimeException | AssertionError e) { // diff-coverage: ignore -- a printer defect
      return type.toString(); // diff-coverage: ignore -- only a printer defect reaches it
    }
  }

  /**
   * Returns {@code " at "} and the first frame of {@code trace} in NullAway's code, or the first
   * frame where none is, since a failure is usually thrown by a library call such as {@code Verify}
   * on NullAway's behalf. Returns an empty string for an empty trace, which a JVM may produce.
   */
  private static String thrower(StackTraceElement[] trace) {
    for (StackTraceElement frame : trace) {
      if (frame.getClassName().startsWith("com.uber.nullaway.")) {
        return " at " + frame;
      }
    }
    return trace.length == 0 ? "" : " at " + trace[0];
  }

  /**
   * Builds the diagnostic for an assignment, a return, or an argument the nullability check
   * rejected.
   *
   * @param targetType the type the pseudo-assignment assigns to
   * @param sourceType the type of the value assigned
   */
  String build(Type targetType, Type sourceType) {
    Runnable listener = buildListener;
    if (listener != null) {
      listener.run();
    }
    NullabilityMismatches recorded =
        new NullabilityMismatches(targetType, sourceType, state.getTypes(), config);
    new CheckIdenticalNullabilityVisitor(state, checks, config, handler, recorded)
        .isSubtype(targetType, sourceType);
    List<NullabilityMismatches.Mismatch> mismatches = recorded.mismatches();
    // the visitor returns false only after a reject call, and the caller saw it return false
    Verify.verify(
        !mismatches.isEmpty(),
        "the check rejected %s for %s without recording a position",
        sourceType,
        targetType);
    List<NullabilityMismatches.Mismatch> listed =
        mismatches.size() > MAX_LISTED_MISMATCHES
            ? mismatches.subList(0, MAX_LISTED_MISMATCHES)
            : mismatches;
    boolean numbered = listed.size() > 1;
    NullabilityMismatches.Mismatch first = listed.get(0);
    TypePath.Summary summary = first.path().summary();
    StringBuilder message = new StringBuilder(summaryLine(mismatches, summary.location()));
    Type viewedSource = sharedView(listed);
    // a node the check compared can be at no position of the type the reader wrote, and then the
    // view of the source the check did compare carries its caret. The view is printed only where
    // it marks a node, since that is all it is printed for
    MarkedType view =
        viewedSource == null
            ? null
            : markedTypeLines(
                SOURCE_SUPERTYPE_LABEL,
                SOURCE_SUPERTYPE_LABEL.length(),
                viewedSource,
                carets(listed, mismatch -> printedViewCaret(mismatch, viewedSource)),
                numbered);
    if (view != null && view.spans().isEmpty()) {
      view = null;
    }
    int labelWidth = view == null ? TYPE_LABEL_WIDTH : SOURCE_SUPERTYPE_LABEL.length();
    MarkedType source =
        markedTypeLines(
            SOURCE_LABEL,
            labelWidth,
            sourceType,
            carets(listed, NullabilityMismatches.Mismatch::sourceCaret),
            numbered);
    message.append(source.lines());
    Type printedView = null;
    if (view != null) {
      message.append(view.lines());
      printedView = viewedSource;
    }
    MarkedType target =
        markedTypeLines(
            TARGET_LABEL,
            labelWidth,
            targetType,
            carets(listed, NullabilityMismatches.Mismatch::targetCaret),
            numbered);
    MarkedType markedSource = view == null ? source : view;
    boolean annotateSource = !numbered && markedSource.marksBareWildcard();
    List<SourceBoundExplanation> sourceBounds = new ArrayList<>();
    for (NullabilityMismatches.Mismatch mismatch : listed) {
      sourceBounds.add(
          sourceBoundExplanation(mismatch, sourceType, printedView, recorded, annotateSource));
    }
    appendImplicitBound(message, sourceBounds.get(0).implicitBound());
    message.append(target.lines());
    omitRepeatedSourceNotes(source, listed, sourceBounds);
    if (view != null) {
      omitRepeatedSourceNotes(view, listed, sourceBounds);
    }
    Map<Integer, String> targetBounds = new HashMap<>();
    Map<Integer, List<String>> targetParameters = new HashMap<>();
    String targetLabel =
        explainTargetBounds(targetType, target, listed, recorded, targetBounds, targetParameters);
    if (!numbered) {
      appendImplicitBound(message, targetLabel);
      if (summary.nested()
          && !caretsLocateDifference(
              first, markedSource, target, sourceBounds.get(0), targetLabel)) {
        message.append("\n  path: ").append(first.path().describe());
      }
    }
    Set<NullabilityMismatches.LowerBoundComparison> explainedLowerBounds =
        Collections.newSetFromMap(new IdentityHashMap<>());
    Set<String> explainedParameters = new HashSet<>();
    for (int i = 0; i < listed.size(); i++) {
      List<String> notes = new ArrayList<>();
      addIfPresent(notes, sourceBounds.get(i).note());
      addIfPresent(notes, targetBounds.get(i));
      for (String parameter :
          Iterables.concat(
              sourceBounds.get(i).parameters(), targetParameters.getOrDefault(i, List.of()))) {
        if (explainedParameters.add(parameter)) {
          notes.add(parameter);
        }
      }
      message.append(
          mismatchDetail(listed.get(i), numbered ? i + 1 : 0, notes, explainedLowerBounds));
    }
    if (mismatches.size() > listed.size()) {
      // a numbered entry stands apart from the next, so the list stays readable, and the count
      // after the list stands apart from it in the same way
      message.append(
          String.format(
              Locale.ROOT,
              "\n\n  and %d more differing position%s, not listed",
              mismatches.size() - listed.size(),
              mismatches.size() - listed.size() == 1 ? "" : "s"));
    }
    return message.toString();
  }

  /**
   * Whether both marks identify the compared nodes. A caret on a wildcard stands for its hidden
   * bound only when the label names that bound and the check stopped there.
   */
  private static boolean caretsLocateDifference(
      NullabilityMismatches.Mismatch mismatch,
      MarkedType source,
      MarkedType target,
      SourceBoundExplanation explanation,
      @Nullable String targetLabel) {
    if (source.spans().isEmpty() || target.spans().isEmpty()) {
      return false;
    }
    var hidden = mismatch.sourceHiddenBound();
    if (hidden != null && (explanation.implicitBound() == null || !hidden.atRoot())) {
      return false;
    }
    return mismatch.targetHiddenBound() == null
        || (targetLabel != null
            && Objects.requireNonNull(mismatch.path().parent())
                .reachesSameNodeAs(Objects.requireNonNull(mismatch.targetCaret())));
  }

  /** Prints a diagnostic operand with the same qualifiers as the marked type lines. */
  private String prettyType(Type type) {
    return new GenericTypePrettyPrintingVisitor(state, List.of(), config).print(type);
  }

  /**
   * The line a reader sees first, and the only one some tools show, so it stands alone: it names
   * where the first difference sits, how many other positions differ, and the pair at the first.
   */
  private String summaryLine(List<NullabilityMismatches.Mismatch> mismatches, String location) {
    NullabilityMismatches.Mismatch first = mismatches.get(0);
    int others = mismatches.size() - 1;
    String where =
        others == 0
            ? location
            : String.format(
                Locale.ROOT,
                "%s and %d other differing position%s",
                location,
                others,
                others == 1 ? "" : "s");
    String requirement = equalityRequirement(first);
    return String.format(
        "incompatible nullability in %s: %ssource has %s where target requires %s",
        where,
        requirement == null ? "" : requirement + "; ",
        prettyType(first.sourceNode()),
        targetRequirement(first));
  }

  /**
   * Explains the equality requirement when the source node is less nullable than the target node.
   * In that direction the two nodes alone would suggest that the comparison should succeed. Returns
   * {@code null} where no explanation is needed.
   */
  private @Nullable String equalityRequirement(NullabilityMismatches.Mismatch mismatch) {
    if (mismatch.relation() != NullabilityMismatches.Relation.SAME
        || !checks.isNullableAnnotated(mismatch.targetNode())) {
      return null;
    }
    TypePath.Step step = mismatch.path().lastStep();
    String subject =
        step != null && step.kind() == TypePath.Step.Kind.ARRAY_ELEMENT
            ? "an array component in an invariant type argument"
            : "a non-wildcard type argument";
    return subject + " must have the same nullability in source and target";
  }

  /**
   * Names what the target requires of the source at {@code mismatch}. A subtype comparison with the
   * sides swapped names {@code a supertype of} the target node. An equality comparison or a subtype
   * comparison in the original direction names the target node itself.
   */
  private String targetRequirement(NullabilityMismatches.Mismatch mismatch) {
    String target = prettyType(mismatch.targetNode());
    return mismatch.relation() == NullabilityMismatches.Relation.SUPERTYPE
        ? "a supertype of " + target
        : target;
  }

  /**
   * Returns the view of the source that every mismatch in {@code listed} without a caret in the
   * written source was compared under, or {@code null} where one of them has no view or two have
   * different ones, as the components of an intersection target do.
   */
  private @Nullable Type sharedView(List<NullabilityMismatches.Mismatch> listed) {
    Type shared = null;
    for (NullabilityMismatches.Mismatch mismatch : listed) {
      if (mismatch.sourceCaret() != null) {
        continue;
      }
      Type view = mismatch.viewedSource();
      if (view == null || (shared != null && !ASTHelpers.isSameType(shared, view, state))) {
        return null;
      }
      shared = view;
    }
    return shared;
  }

  /** Returns the caret {@code caret} gives each mismatch, in order. */
  private static List<@Nullable TypePath> carets(
      List<NullabilityMismatches.Mismatch> mismatches,
      Function<NullabilityMismatches.Mismatch, @Nullable TypePath> caret) {
    List<@Nullable TypePath> paths = new ArrayList<>();
    for (NullabilityMismatches.Mismatch mismatch : mismatches) {
      paths.add(caret.apply(mismatch));
    }
    return paths;
  }

  /**
   * Prints {@code type} on a line keyed {@code label}, padded to {@code labelWidth} so that the
   * types of one message start in the same column, with a caret run under each position in {@code
   * paths} and, where {@code numbered}, the index of each under its caret.
   *
   * <p>Pointing at the position is what naming the type variable cannot do. One type may hold
   * several arguments for identically named variables — {@code Map<List<Long>, List<Float>>} has
   * two for {@code E} of {@code List} — so a name leaves the reader to work out which occurrence is
   * meant, and even a unique name makes them map it back onto the printed type themselves.
   */
  private MarkedType markedTypeLines(
      String label, int labelWidth, Type type, List<@Nullable TypePath> paths, boolean numbered) {
    Consumer<String> listener = markedTypeListener;
    if (listener != null) {
      listener.accept(label);
    }
    var printer = new GenericTypePrettyPrintingVisitor(state, paths, config);
    String printed = printer.print(type);
    int[] columns = displayColumns(printed);
    List<MarkSpan> spans = new ArrayList<>();
    for (var range : printer.ranges()) {
      boolean bare = range.end() == range.start() + 1 && printed.charAt(range.start()) == '?';
      spans.add(
          new MarkSpan(
              columns[range.start()], columns[range.end()], range.depth(), range.indices(), bare));
    }
    // each depth of nesting, outermost first, gets a caret row and, where numbered, number rows
    // under it, so a node marked inside a marked node still gets a run of its own. A label goes on
    // the first number row of its depth that leaves a space before it, so two labels never run
    // together, and a depth's number rows all come before the next depth's caret row
    spans.sort(Comparator.comparingInt(MarkSpan::depth).thenComparingInt(MarkSpan::start));
    List<StringBuilder> rows = new ArrayList<>();
    StringBuilder carets = new StringBuilder();
    List<StringBuilder> numberRows = new ArrayList<>();
    int depth = -1;
    for (MarkSpan span : spans) {
      if (span.depth() != depth) {
        addDepthRows(rows, carets, numberRows, numbered);
        depth = span.depth();
        carets = new StringBuilder();
        numberRows = new ArrayList<>();
      }
      padTo(carets, span.start()).append("^".repeat(Math.max(span.end() - span.start(), 1)));
      StringBuilder numbers = null;
      for (StringBuilder row : numberRows) {
        if (row.length() < span.start()) {
          numbers = row;
          break;
        }
      }
      if (numbers == null) {
        numbers = new StringBuilder();
        numberRows.add(numbers);
      }
      padTo(numbers, span.start()).append(Joiner.on(',').join(span.indices()));
    }
    addDepthRows(rows, carets, numberRows, numbered);
    String prefix = "  " + padTo(new StringBuilder(label + ":"), labelWidth + 1) + " ";
    String line = "\n" + prefix + printed;
    for (StringBuilder row : rows) {
      line += "\n" + " ".repeat(prefix.length()) + row;
    }
    return new MarkedType(line, spans);
  }

  /**
   * Adds the rows of one depth of nesting to {@code rows}: its caret row and, where {@code
   * numbered}, its number rows. Adds nothing where the depth has no caret.
   */
  private static void addDepthRows(
      List<StringBuilder> rows,
      StringBuilder carets,
      List<StringBuilder> numberRows,
      boolean numbered) {
    if (carets.length() == 0) {
      return;
    }
    rows.add(carets);
    if (numbered) {
      rows.addAll(numberRows);
    }
  }

  /**
   * Maps UTF-16 offsets at code point boundaries to columns, counting one column per code point as
   * javac does for the caret under a source line.
   */
  @VisibleForTesting
  static int[] displayColumns(String text) {
    int[] columns = new int[text.length() + 1];
    for (int i = 0; i < text.length(); ) {
      int next = i + Character.charCount(text.codePointAt(i));
      columns[next] = columns[i] + 1;
      i = next;
    }
    return columns;
  }

  /**
   * The columns of one marked node in the printed type, from {@code start} to {@code end}, the
   * number of marked nodes around it, and the one-based numbers of the mismatches it marks.
   */
  private record MarkSpan(
      int start, int end, int depth, List<Integer> indices, boolean bareWildcard) {}

  /** The rendered type lines and the marked spans they show. */
  private record MarkedType(String lines, List<MarkSpan> spans) {

    /** Returns whether the first caret marks a bare wildcard. */
    boolean marksBareWildcard() {
      return !spans.isEmpty() && spans.get(0).bareWildcard();
    }
  }

  /** Appends the bound beside the last caret of an unnumbered message. */
  private static void appendImplicitBound(StringBuilder message, @Nullable String bound) {
    if (bound != null) {
      message.append(" implicit upper bound: ").append(bound);
    }
  }

  /** Retains one note per distinct bound at a single printed source position. */
  private void omitRepeatedSourceNotes(
      MarkedType row,
      List<NullabilityMismatches.Mismatch> listed,
      List<SourceBoundExplanation> explanations) {
    for (MarkSpan span : row.spans()) {
      List<Integer> explained = new ArrayList<>();
      for (int number : span.indices()) {
        int index = number - 1;
        String note = explanations.get(index).note();
        if (note == null) {
          continue;
        }
        var hidden = Objects.requireNonNull(listed.get(index).sourceHiddenBound());
        boolean repeated =
            explained.stream()
                .anyMatch(
                    previous ->
                        note.equals(explanations.get(previous).note())
                            && new BoundTypeComparison(null)
                                .matches(
                                    Objects.requireNonNull(listed.get(previous).sourceHiddenBound())
                                        .bound(),
                                    hidden.bound()));
        if (repeated) {
          explanations.set(index, SourceBoundExplanation.NONE);
        } else {
          explained.add(index);
        }
      }
    }
  }

  /**
   * Returns the inline label for a single bare target wildcard whose bound the declaration of its
   * printed class verifies. Other printable bounds get one note per distinct bound at each caret,
   * including a caret under a lower-bounded wildcard. A bound verified against the printed class
   * names its type parameter, and {@code parameters} receives a note for each other type parameter
   * that bound prints. A bound the declaration does not verify gets a note that says only that
   * NullAway used it.
   */
  private @Nullable String explainTargetBounds(
      Type targetType,
      MarkedType target,
      List<NullabilityMismatches.Mismatch> listed,
      NullabilityMismatches recorded,
      Map<Integer, String> notes,
      Map<Integer, List<String>> parameters) {
    for (MarkSpan span : target.spans()) {
      List<Type> explained = new ArrayList<>();
      for (int number : span.indices()) {
        int index = number - 1;
        var mismatch = listed.get(index);
        Type bound = mismatch.targetHiddenBound();
        if (bound == null
            || explained.stream()
                .anyMatch(previous -> new BoundTypeComparison(null).matches(previous, bound))) {
          continue;
        }
        PrintedHolder holder = printedHolder(targetType, mismatch.targetCaret());
        String label =
            holder == null
                ? null
                : verifiedBound(
                    holder,
                    bound,
                    recorded,
                    new BoundArguments(mismatch.targetProjection(), false));
        String named = label == null ? null : named(Objects.requireNonNull(holder));
        if (named != null) {
          parameters.put(index, typeParameterNotes(Objects.requireNonNull(holder)));
          if (listed.size() == 1 && span.bareWildcard()) {
            return label + " (from " + named + ")";
          }
        }
        String printed = label == null ? printableBound(bound) : label;
        if (printed == null) {
          continue;
        }
        explained.add(bound);
        Type wildcard = nodeAt(targetType, Objects.requireNonNull(mismatch.targetCaret()).steps());
        String printedWildcard = prettyType(Objects.requireNonNull(wildcard));
        if (label == null) {
          // This is the bound the check compared. Where the path to the wildcard passes through a
          // supertype or an enclosing type the message does not print, it need not be the
          // wildcard's own bound, so the note says only that NullAway used it.
          notes.put(
              index,
              "for the marked "
                  + printedWildcard
                  + " in the target, NullAway uses the upper bound "
                  + printed
                  + ".");
        } else {
          notes.put(
              index,
              implicitBoundNote(printedWildcard, TARGET_LABEL, printed, " (from " + named + ")"));
        }
      }
    }
    return null;
  }

  /**
   * Returns the note {@code the marked ? in the source has implicit upper bound B (from T of C).}
   *
   * @param wildcard the printed wildcard, {@code ?} or {@code ? super X}
   * @param side the key of the type line that marks it
   * @param ending text that goes after the bound and before the final period, such as {@code (from
   *     T of C)} where the message verifies the type parameter the bound comes from
   */
  private static String implicitBoundNote(
      String wildcard, String side, String bound, String ending) {
    return String.format(
        "the marked %s in the %s has implicit upper bound %s%s.", wildcard, side, bound, ending);
  }

  /** Names the type parameter at the caret of {@code holder} as {@code T of C}. */
  private static String named(PrintedHolder holder) {
    return holder.formal().tsym.getSimpleName() + " of " + holder.type().tsym.getSimpleName();
  }

  /** Maps each type parameter of {@code owner} to its zero-based position. */
  private static Map<Symbol, Integer> parameterPositions(Symbol.ClassSymbol owner) {
    Map<Symbol, Integer> positions = new HashMap<>();
    int position = 0;
    // javac's List is linked, so walk it once instead of indexing it
    for (Symbol.TypeVariableSymbol parameter : owner.getTypeParameters()) {
      positions.put(parameter, position++);
    }
    return positions;
  }

  /**
   * Returns {@code X is the first type argument of Box.} for each type parameter other than the one
   * at the caret that the declared bound of {@code holder} prints. Such a type parameter prints by
   * name because {@code holder} gives it a wildcard, so the printed type does not show it.
   */
  private static List<String> typeParameterNotes(PrintedHolder holder) {
    List<String> notes = new ArrayList<>();
    Map<Symbol.ClassSymbol, Map<Symbol, Integer>> positions = new HashMap<>();
    Type.TypeVar own = holder.formal();
    printsTypeVariable(
        holder.declaredBound(),
        variable -> {
          Symbol.ClassSymbol owner = typeVariableOwner(variable);
          if (owner != null && !own.tsym.equals(variable.tsym)) {
            notes.add(
                String.format(
                    "%s is %s of %s.",
                    variable.tsym.getSimpleName(),
                    typeArgumentAt(
                        Objects.requireNonNull(
                            positions
                                .computeIfAbsent(
                                    owner, NullabilityMismatchMessage::parameterPositions)
                                .get(variable.tsym))),
                    owner.getSimpleName()));
          }
          // keep searching: every type parameter the bound prints gets its note
          return false;
        });
    return notes;
  }

  /**
   * Names the type argument at {@code index}: {@code the first type argument} for {@code 0}, and
   * {@code type argument 11} past the tenth.
   */
  private static String typeArgumentAt(int index) {
    String[] ordinals = {
      "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth"
    };
    return index < ordinals.length
        ? "the " + ordinals[index] + " type argument"
        : "type argument " + (index + 1);
  }

  /** Adds {@code note} to {@code notes} unless it is {@code null}. */
  private static void addIfPresent(List<String> notes, @Nullable String note) {
    if (note != null) {
      notes.add(note);
    }
  }

  /** Pads {@code line} with spaces up to {@code column}, so the next run starts there. */
  private static StringBuilder padTo(StringBuilder line, int column) {
    if (line.length() < column) {
      line.append(" ".repeat(column - line.length()));
    }
    return line;
  }

  /**
   * Returns where {@code mismatch} is marked on the {@code source supertype} line that prints
   * {@code printedView}, or {@code null} where it is not marked there. A mismatch with a caret in
   * the written source has no second mark in the view. Neither line carries a mark when the
   * differing node is absent from both printed types.
   */
  private @Nullable TypePath printedViewCaret(
      NullabilityMismatches.Mismatch mismatch, @Nullable Type printedView) {
    Type view = mismatch.viewedSource();
    return mismatch.sourceCaret() == null
            && printedView != null
            && view != null
            && ASTHelpers.isSameType(view, printedView, state)
        ? mismatch.viewCaret()
        : null;
  }

  /**
   * Returns the lines that describe one mismatch below the two types: for a numbered entry its
   * position and the pair the first line names only for the first entry, and for any mismatch the
   * applicable {@code notes} and lower-bound explanation.
   */
  private String mismatchDetail(
      NullabilityMismatches.Mismatch mismatch,
      int number,
      List<String> notes,
      Set<NullabilityMismatches.LowerBoundComparison> explainedLowerBounds) {
    String header = number == 0 ? "  " : "  " + number + ". ";
    String body = " ".repeat(header.length());
    StringBuilder detail = new StringBuilder();
    if (number != 0) {
      detail.append("\n\n").append(header).append("path: ").append(mismatch.path().describe());
      detail.append("\n").append(body).append(SOURCE_LABEL).append(": ");
      detail.append(prettyType(mismatch.sourceNode()));
      detail.append("\n").append(body).append(TARGET_LABEL).append(": ");
      detail.append(targetRequirement(mismatch));
      String requirement = equalityRequirement(mismatch);
      if (requirement != null) {
        detail.append(" (").append(requirement).append(')');
      }
    }
    for (String note : notes) {
      detail.append("\n").append(body).append("note: ").append(note);
    }
    var lowerBound = mismatch.lowerBound();
    if (lowerBound != null && explainedLowerBounds.add(lowerBound)) {
      Type targetInput = lowerBound.targetInput();
      Type sourceInput = lowerBound.sourceInput();
      detail.append("\n").append(body).append("reason: ");
      if (differsOnlyInTopLevelNullness(lowerBound)) {
        detail.append(
            String.format(
                "? super %s requires a type argument that allows null, which %s does not.",
                prettyType(targetInput), prettyType(sourceInput)));
      } else {
        detail.append(
            String.format(
                "the target's ? super bound %s must be a subtype of %s.",
                prettyType(targetInput), prettyType(sourceInput)));
        String supertype =
            mismatch.targetCaret() == null ? declaredSupertype(targetInput, sourceInput) : null;
        if (supertype != null) {
          detail.append("\n").append(body).append("note: ").append(supertype);
        }
      }
    }
    return detail.toString();
  }

  /**
   * Whether the two inputs of {@code lowerBound} are the same type, differ only in that the
   * target's is {@code @Nullable} at its top level, and the source's is not a type variable. The
   * check stops at that difference, so the inputs themselves are compared below it.
   */
  private boolean differsOnlyInTopLevelNullness(
      NullabilityMismatches.LowerBoundComparison lowerBound) {
    Type targetInput = lowerBound.targetInput();
    Type sourceInput = lowerBound.sourceInput();
    // A reported pair of the same type whose target is not @Nullable at the top differs below it,
    // so the walk below rejects it as well; the check states the condition the wording needs.
    boolean nullableTarget = checks.isNullableAnnotated(targetInput);
    // a type variable without @Nullable may still be instantiated with a nullable type, so it does
    // not refuse null, and only the subtype wording holds for it
    if (!nullableTarget // mutant: equivalent RemoveConditionalMutator_EQUAL_IF#1 -- see above
        || sourceInput instanceof Type.TypeVar
        || !state.getTypes().isSameType(targetInput, sourceInput)) {
      return false;
    }
    // the same type: both are arrays or neither is, with as many type arguments
    BoundTypeComparison comparison = new BoundTypeComparison(null);
    if (targetInput instanceof Type.ArrayType array) {
      return comparison.matches(array.elemtype, state.getTypes().elemtype(sourceInput));
    }
    Iterator<Type> otherArguments = sourceInput.getTypeArguments().iterator();
    for (Type argument : targetInput.getTypeArguments()) {
      if (!comparison.matches(argument, otherArguments.next())) {
        return false;
      }
    }
    return comparison.matches(targetInput.getEnclosingType(), sourceInput.getEnclosingType());
  }

  /**
   * Returns {@code Fixed extends Base<@Nullable String>.} where {@code targetInput} is not
   * {@code @Nullable} and {@code sourceInput} is a class type of a proper supertype of the class or
   * bound of {@code targetInput}, or {@code null} otherwise. The subtype check compares that
   * supertype view, which the caller prints where the target line has no caret because the node the
   * check compared is in the view only.
   */
  private @Nullable String declaredSupertype(Type targetInput, Type sourceInput) {
    // the supertype view drops a top-level @Nullable, so a nullable target would read as a subtype
    // of a non-null type
    if (checks.isNullableAnnotated(targetInput)) {
      return null;
    }
    // a type-variable or capture source has no class to view the target as, so there is no note
    boolean classSource = sourceInput.tsym instanceof Symbol.ClassSymbol;
    if (!classSource) { // diff-coverage: ignore -- no test has such a source without a caret
      return null; // diff-coverage: ignore -- no test has such a source without a caret
    }
    Symbol.ClassSymbol superclass = (Symbol.ClassSymbol) sourceInput.tsym;
    // The caller passes no class target of the source's own class: such a target holds the
    // compared node as written, so the target line is marked. Without this check an array target
    // and source, which share the array class, would get no view either.
    boolean sameClass = targetInput.tsym.equals(superclass);
    if (sameClass) { // mutant: equivalent RemoveConditionalMutator_EQUAL_ELSE -- see above
      return null;
    }
    // an intersection's class or the array class is no declared supertype, so it has no view
    Type view = TypeSubstitutionUtils.asSuper(state.getTypes(), targetInput, superclass, config);
    if (view == null) {
      return null;
    }
    // a type variable extends its bounds, whether they are classes or interfaces
    String relation =
        superclass.isInterface()
                && targetInput instanceof Type.ClassType
                && !targetInput.tsym.isInterface()
            ? "implements"
            : "extends";
    return prettyType(targetInput) + " " + relation + " " + prettyType(view) + ".";
  }

  /**
   * Explains a source wildcard beside its caret or in a separate note.
   *
   * @param parameters a note for each type parameter other than its own that the bound prints
   */
  private record SourceBoundExplanation(
      @Nullable String note, @Nullable String implicitBound, List<String> parameters) {
    static final SourceBoundExplanation NONE = new SourceBoundExplanation(null, null, List.of());

    /** Explains the wildcard in {@code note} alone. */
    static SourceBoundExplanation note(String note) {
      return new SourceBoundExplanation(note, null, List.of());
    }
  }

  /**
   * Says what upper bound the source wildcard has and, where the message prints the type parameter
   * it comes from, names that parameter. Produces no explanation where the printed node is not a
   * wildcard, its bound is written out, the check compared no bound below it, the wildcard's own
   * type parameter declares a different bound (#2206), the rendered bound of a written wildcard
   * differs from the compared bound, or {@link #printableBound} cannot render the bound of a
   * capture.
   *
   * <p>A wildcard with no explicit upper bound and a captured one both take a bound the printed
   * type does not state, and a reader who is not told what it is reads the two bounds as a
   * contradiction. Both kinds take the same decision of where the bound comes from: the type
   * parameter at the wildcard's position on the printed type that marks it, which for a capture
   * must also be the one the capture instantiates. Where the class's default explains the
   * difference, as {@link #boundOrigin} decides, the note says that the bound is {@code @Nullable}
   * because NullAway treats the class as unannotated. That decision accounts for package
   * configuration and library models as well as source annotations.
   *
   * @param sourceType the source type the {@code source} line prints
   * @param printedView the view of the source the {@code source supertype} line prints, or {@code
   *     null} where no such line is printed
   * @param annotateCaret whether a bare {@code ?} carries the unnumbered source caret
   */
  private SourceBoundExplanation sourceBoundExplanation(
      NullabilityMismatches.Mismatch mismatch,
      Type sourceType,
      @Nullable Type printedView,
      NullabilityMismatches recorded,
      boolean annotateCaret) {
    // the node the caret sits on, not the one that differs: the note answers a reader who is
    // looking at a wildcard and reading that the source has a bound the wildcard does not print
    Type printedNode = mismatch.sourcePrintedNode();
    Type.WildcardType wildcard = GenericsUtils.asWildcard(printedNode);
    // the note states the bound the check compared, so it has nothing to say where the check did
    // not go below the wildcard
    NullabilityMismatches.HiddenBound hidden = mismatch.sourceHiddenBound();
    if (wildcard == null || hidden == null) {
      return SourceBoundExplanation.NONE;
    }
    // the step that reached the wildcard in the printed type that marks it names the type parameter
    // it instantiates there; javac's own link, WildcardType.bound, names a type parameter of
    // whatever supertype the wildcard was last substituted into, which an unrelated earlier
    // statement can change
    TypePath caret = mismatch.sourceCaret();
    Type printed = sourceType;
    if (caret == null) {
      caret = printedViewCaret(mismatch, printedView);
      printed = printedView;
    }
    PrintedHolder holder = printedHolder(printed, caret);
    // compared: the type parameter whose bound the check compared, recorded where it compared it.
    // own: the wildcard's own type parameter, the one at its position on the printed type that
    // marks it, or, where no printed type does, the one javac links the wildcard to
    Type.TypeVar compared = hidden.formal();
    Type.TypeVar own = holder != null ? holder.formal() : wildcard.bound;
    BoundArguments projection = new BoundArguments(mismatch.sourceProjection(), false);
    if (own != null && compared != null && !boundsAgree(own, compared, projection)) {
      // the note would attribute the compared bound to a type parameter that declares another
      // (#2206)
      return SourceBoundExplanation.NONE;
    }
    BoundOrigin origin =
        compared == null ? null : boundOrigin(holder, compared, wildcard, printedNode, hidden);
    String bound =
        origin == null
            ? printableBound(hidden.bound())
            : verifiedBound(origin.holder(), hidden.bound(), recorded, projection);
    if (bound == null) {
      return SourceBoundExplanation.NONE;
    }
    if (printedNode instanceof Type.CapturedType) {
      return new SourceBoundExplanation(
          capturedWildcardNote(wildcard, origin, bound),
          null,
          origin == null ? List.of() : typeParameterNotes(origin.holder()));
    }
    if (wildcard.kind == BoundKind.EXTENDS) {
      return SourceBoundExplanation.NONE; // diff-coverage: ignore -- the bound is explicit
    }
    // ? has an upper bound, Object as the JLS writes it (4.5.1), and ? super X has none of its
    // own; capture conversion gives both the bound of the type parameter (5.1.10)
    String printedWildcard =
        wildcard.kind == BoundKind.UNBOUND ? "?" : "? super " + prettyType(wildcard.type);
    if (caret == null) {
      return SourceBoundExplanation.note(
          String.format(
              "a %s in a supertype of the source has implicit upper bound %s.",
              printedWildcard, bound));
    }
    String side = mismatch.sourceCaret() == null ? SOURCE_SUPERTYPE_LABEL : SOURCE_LABEL;
    if (origin == null) {
      return SourceBoundExplanation.note(implicitBoundNote(printedWildcard, side, bound, ""));
    }
    List<String> parameters = typeParameterNotes(origin.holder());
    if (annotateCaret) {
      return new SourceBoundExplanation(
          origin.unannotatedNote(),
          String.format("%s (from %s)", bound, origin.named()),
          parameters);
    }
    return new SourceBoundExplanation(
        implicitBoundNote(
            printedWildcard,
            side,
            bound,
            " (from " + origin.named() + ")" + origin.unannotatedEnding()),
        null,
        parameters);
  }

  /** Returns the class and type parameter at a printed type argument, if the caret marks one. */
  private @Nullable PrintedHolder printedHolder(@Nullable Type printed, @Nullable TypePath caret) {
    if (caret == null) {
      return null;
    }
    TypePath.Step step = caret.lastStep();
    if (step == null || step.kind() != TypePath.Step.Kind.TYPE_ARGUMENT) {
      return null;
    }
    Type parent =
        nodeAt(Objects.requireNonNull(printed), Objects.requireNonNull(caret.parent()).steps());
    // TypePath.childAt only descends into a type argument of a class type.
    Type.ClassType holder = (Type.ClassType) Objects.requireNonNull(parent);
    // the caret's step names the same type parameter, but records none where it ran past the
    // declared ones, which a printed class type with this argument never does
    Type.TypeVar formal = (Type.TypeVar) holder.tsym.type.getTypeArguments().get(step.index());
    return new PrintedHolder(holder, formal, boundWithConcreteArguments(holder, formal));
  }

  /**
   * A printed class type that holds the wildcard as a type argument.
   *
   * @param type the printed class type
   * @param formal the type parameter at the wildcard's position among the type arguments of {@code
   *     type}
   * @param declaredBound the upper bound {@code formal} declares, with the type arguments of {@code
   *     type} that are neither wildcards nor captures substituted
   */
  private record PrintedHolder(Type.ClassType type, Type.TypeVar formal, Type declaredBound) {}

  /**
   * The type parameter a note names as where the source wildcard takes its upper bound from.
   *
   * @param holder the printed class type that holds the wildcard at that type parameter's position
   * @param unannotatedClass the class of the type parameter whose bound the check compared, where
   *     NullAway's default for unannotated code explains the difference, as {@link #boundOrigin}
   *     decides; {@code null} otherwise
   */
  private record BoundOrigin(PrintedHolder holder, Symbol.@Nullable ClassSymbol unannotatedClass) {

    /** Names the type parameter as {@code T of Map}. */
    String named() {
      return NullabilityMismatchMessage.named(holder);
    }

    /** Explains a nullable bound that comes from the default for unannotated classes. */
    @Nullable String unannotatedNote() {
      return unannotatedClass == null
          ? null
          : "the bound is @Nullable because "
              + unannotatedClass.getSimpleName()
              + " is unannotated";
    }

    /** Appends the same explanation to a longer wildcard note. */
    String unannotatedEnding() {
      String note = unannotatedNote();
      return note == null ? "" : "; " + note;
    }
  }

  /**
   * Returns the type parameter of {@code holder} that the source wildcard takes its upper bound
   * from, or {@code null} where no type parameter the message prints is that one: {@code holder} is
   * {@code null}, or {@code printedNode} is a capture that does not instantiate the type parameter
   * at the caret's position, because javac records no type parameter for its wildcard or records
   * another one.
   *
   * <p>The type parameter carries the class of {@code compared} as the class to call unannotated
   * where three things hold: the types differ at {@code hidden.bound()} itself, not below it; that
   * bound keeps the class {@code compared} declares, so capture conversion did not replace it; and
   * both it and the declared bound of the named type parameter are {@code @Nullable} solely through
   * the annotation NullAway adds for unannotated code.
   *
   * @param compared the type parameter whose bound the check compared for the wildcard, which the
   *     caller has found to declare the bound the type parameter of {@code holder} declares
   * @param printedNode the wildcard or capture under the caret
   * @param wildcard {@code printedNode} as a wildcard, the captured one for a capture
   * @param hidden the bound the check compared for the wildcard, and whether the mismatch is at
   *     that bound
   */
  private @Nullable BoundOrigin boundOrigin(
      @Nullable PrintedHolder holder,
      Type.TypeVar compared,
      Type.WildcardType wildcard,
      Type printedNode,
      NullabilityMismatches.HiddenBound hidden) {
    if (holder == null) {
      return null;
    }
    Type.TypeVar formal = holder.formal();
    // a capture made elsewhere can stand at this position, as where duplicate(List<T>) substitutes
    // a capture of List<?> for K of Map. WildcardType.bound names the type parameter the wildcard
    // was last substituted for, which need not be the one at this position, so it only confirms
    // the caret's type parameter and never names one by itself
    Type.TypeVar instantiated = wildcard.bound;
    if (printedNode instanceof Type.CapturedType
        && (instantiated == null || !instantiated.tsym.equals(formal.tsym))) {
      return null;
    }
    // the ending says why the compared bound is @Nullable, so that @Nullable has to be the one
    // NullAway adds for unannotated code, both on the bound the check compared and on the bound of
    // the type parameter the note names. NullAway adds that default only to a bound that keeps the
    // class its type parameter declares; a bound capture conversion replaced, as B extends A with
    // A instantiated, takes its nullness from the type argument, written or inferred. That default
    // sits on the bound itself, so it explains the mismatch only where the types differ there
    Type comparedBound = hidden.bound();
    Symbol.ClassSymbol comparedClass = typeVariableOwner(compared);
    boolean unannotated =
        comparedClass != null
            && hidden.atRoot()
            && GenericsUtils.fromUnannotatedMethodOrClass(compared.tsym, config, handler, state)
            && comparedBound.tsym.equals(compared.getUpperBound().tsym)
            && GenericsUtils.hasSyntheticNullable(comparedBound, state)
            && GenericsUtils.hasSyntheticNullable(
                GenericsUtils.declaredUpperBound(formal, state, config, handler), state);
    return new BoundOrigin(holder, unannotated ? comparedClass : null);
  }

  /**
   * Whether {@code named}, the type parameter a note would name, declares the bound the check
   * compared for {@code compared}. The declaration and nullness of each node must agree. The
   * recorded {@code projection} supplies the arguments of the compared class along this path, even
   * when that class is nested in another supertype argument.
   */
  private boolean boundsAgree(
      Type.TypeVar named, Type.TypeVar compared, BoundArguments projection) {
    if (named.tsym.equals(compared.tsym)) {
      return true;
    }
    Type namedBound = GenericsUtils.declaredUpperBound(named, state, config, handler);
    Type comparedBound = GenericsUtils.declaredUpperBound(compared, state, config, handler);
    return new BoundTypeComparison(null).matches(namedBound, projection.apply(comparedBound));
  }

  /**
   * Compares bound structure, declaration identity, and nullness without expanding type variables.
   */
  private final class BoundTypeComparison {
    private final @Nullable Function<Type.CapturedType, Symbol.TypeSymbol> declarationOf;
    private final IdentityHashMap<Type, Set<Type>> visited = new IdentityHashMap<>();
    private final Set<Symbol.TypeSymbol> checkedProjections = new HashSet<>();

    private BoundTypeComparison(
        @Nullable Function<Type.CapturedType, Symbol.TypeSymbol> declarationOf) {
      this.declarationOf = declarationOf;
    }

    /**
     * Checks that {@code declared} denotes {@code compared}. A capture created by this comparison
     * can stand for the declared parameter it instantiates. An explicit non-null use distinguishes
     * uses of the same type variable when its upper bound permits nullable instantiations.
     */
    @SuppressWarnings({"ReferenceEquality", "TypeEquals"}) // deliberate reference equality check
    private boolean matches(Type declared, Type compared) {
      if (declared == compared) {
        return true;
      }
      if (!visited
          .computeIfAbsent(declared, unused -> Collections.newSetFromMap(new IdentityHashMap<>()))
          .add(compared)) {
        return true;
      }
      var listener = boundPairListener;
      if (listener != null) {
        listener.accept(declared, compared);
      }
      if (declared.getTag() != compared.getTag()
          || checks.isNullableAnnotated(declared) != checks.isNullableAnnotated(compared)) {
        return false;
      }
      if (declared instanceof Type.IntersectionClassType intersection) {
        return compared instanceof Type.IntersectionClassType other
            && matchesIntersection(intersection, other);
      }
      if (compared instanceof Type.IntersectionClassType
          || !Objects.equals(declared.tsym, comparedDeclaration(declared, compared))) {
        return false;
      }
      if (declared instanceof Type.TypeVar variable
          && GenericsUtils.isAnnotatedAsNonNull(declared, config)
              != GenericsUtils.isAnnotatedAsNonNull(compared, config)
          && checkedProjections.add(variable.tsym)) {
        var projection = projectionListener;
        if (projection != null) {
          projection.accept(variable.tsym);
        }
        if (GenericsUtils.upperBoundIsNullable(variable.asElement(), config, handler, state)) {
          return false;
        }
      }
      if (declared instanceof Type.ArrayType array && compared instanceof Type.ArrayType other) {
        return matches(array.elemtype, other.elemtype);
      }
      if (declared instanceof Type.WildcardType wildcard
          && compared instanceof Type.WildcardType other) {
        return wildcard.kind == other.kind
            && (wildcard.kind == BoundKind.UNBOUND || matches(wildcard.type, other.type));
      }
      if (declared instanceof Type.ClassType classType
          && compared instanceof Type.ClassType other) {
        Iterator<Type> arguments = classType.getTypeArguments().iterator();
        Iterator<Type> otherArguments = other.getTypeArguments().iterator();
        while (arguments.hasNext() && otherArguments.hasNext()) {
          if (!matches(arguments.next(), otherArguments.next())) {
            return false;
          }
        }
        return !arguments.hasNext()
            && !otherArguments.hasNext()
            && matches(classType.getEnclosingType(), other.getEnclosingType());
      }
      return true;
    }

    /** Resolves a recorded capture to its declaration when the note uses a type parameter. */
    private Symbol.@Nullable TypeSymbol comparedDeclaration(Type declared, Type compared) {
      if (declarationOf != null
          && declared instanceof Type.TypeVar
          && !(declared instanceof Type.CapturedType)
          && compared instanceof Type.CapturedType capture) {
        return declarationOf.apply(capture);
      }
      return compared.tsym;
    }

    /** Matches intersection components by declaration, independent of their order. */
    private boolean matchesIntersection(
        Type.IntersectionClassType declared, Type.IntersectionClassType compared) {
      IdentityHashMap<Symbol.TypeSymbol, Type> components = new IdentityHashMap<>();
      for (Type component : declared.getExplicitComponents()) {
        components.put(component.tsym, component);
      }
      for (Type component : compared.getExplicitComponents()) {
        Type counterpart = components.remove(component.tsym);
        if (counterpart == null || !matches(counterpart, component)) {
          return false;
        }
      }
      return components.isEmpty();
    }
  }

  /** Describes the capture using the verified declaration or an unnamed printable bound. */
  private String capturedWildcardNote(
      Type.WildcardType wildcard, @Nullable BoundOrigin origin, String bound) {
    String captured = "capture of " + prettyType(wildcard);
    return origin == null
        ? String.format("%s is a captured wildcard whose upper bound is %s.", captured, bound)
        : String.format(
            "%s is the captured type argument for %s, whose upper bound is %s%s.",
            captured, origin.named(), bound, origin.unannotatedEnding());
  }

  /**
   * Checks the declaration with captures substituted in their original positions. Prints the
   * declaration with those positions left as formals, even when several hold the same capture.
   */
  private @Nullable String verifiedBound(
      PrintedHolder holder,
      Type compared,
      NullabilityMismatches recorded,
      BoundArguments projection) {
    Type declared = holder.declaredBound();
    Type instantiated =
        printsTypeVariable(compared, Type.CapturedType.class::isInstance)
            ? new BoundArguments(holder.type(), true).apply(declared)
            : declared;
    BoundTypeComparison comparison =
        new BoundTypeComparison(
            capture -> {
              Type.TypeVar formal = recorded.formalOfCapture(capture);
              if (formal == null) {
                return capture.tsym;
              }
              return projection.symbols.getOrDefault(formal.tsym, formal.tsym);
            });
    return comparison.matches(instantiated, compared) ? printableBound(declared) : null;
  }

  /** Returns the bound only if all its type variables have printable names. */
  private @Nullable String printableBound(Type bound) {
    return printsTypeVariable(bound, Type.CapturedType.class::isInstance)
        ? null
        : prettyType(bound);
  }

  /**
   * Returns whether {@code type} prints a type variable for which {@code matches} holds, a capture
   * included. A type variable prints as its name, so its bounds are not searched.
   */
  private static boolean printsTypeVariable(Type type, Predicate<Type.TypeVar> matches) {
    return type.accept(
        new Types.DefaultTypeVisitor<Boolean, @Nullable Void>() {
          @Override
          public Boolean visitClassType(Type.ClassType t, @Nullable Void unused) {
            if (t instanceof Type.IntersectionClassType intersection) {
              return anyPrints(intersection.getComponents());
            }
            return anyPrints(t.getTypeArguments()) || t.getEnclosingType().accept(this, null);
          }

          private boolean anyPrints(List<? extends Type> types) {
            for (Type component : types) {
              if (component.accept(this, null)) {
                return true;
              }
            }
            return false;
          }

          @Override
          public Boolean visitWildcardType(Type.WildcardType t, @Nullable Void unused) {
            return t.type.accept(this, null);
          }

          @Override
          public Boolean visitArrayType(Type.ArrayType t, @Nullable Void unused) {
            return t.elemtype.accept(this, null);
          }

          @Override
          public Boolean visitTypeVar(Type.TypeVar t, @Nullable Void unused) {
            return matches.test(t);
          }

          @Override
          public Boolean visitCapturedType(Type.CapturedType t, @Nullable Void unused) {
            return matches.test(t);
          }

          @Override
          public Boolean visitType(Type t, @Nullable Void unused) {
            return false;
          }
        },
        null);
  }

  /**
   * Substitutes the concrete arguments of {@code holder} and its enclosing types into the upper
   * bound of {@code formal}. Wildcards and captures retain the corresponding formal variable.
   */
  private Type boundWithConcreteArguments(Type.ClassType holder, Type.TypeVar formal) {
    Type declared = GenericsUtils.declaredUpperBound(formal, state, config, handler);
    return new BoundArguments(holder, false).apply(declared);
  }

  /**
   * Substitutions for a holder and its enclosing types. Checking a declaration uses the types,
   * while matching each capture needs only the corresponding argument symbol.
   */
  private final class BoundArguments {
    private final ListBuffer<Type> from = new ListBuffer<>();
    private final ListBuffer<Type> to = new ListBuffer<>();
    private final IdentityHashMap<Symbol.TypeSymbol, Symbol.TypeSymbol> symbols =
        new IdentityHashMap<>(0);

    /** Collects either captures or concrete arguments. Wildcards retain their formals. */
    BoundArguments(@Nullable Type holder, boolean captures) {
      for (Type level = holder;
          level instanceof Type.ClassType classType;
          level = classType.getEnclosingType()) {
        Iterator<Type> arguments = classType.getTypeArguments().iterator();
        Iterator<Type> formals = classType.tsym.type.getTypeArguments().iterator();
        while (arguments.hasNext() && formals.hasNext()) {
          var listener = argumentListener;
          if (listener != null) {
            listener.accept(classType);
          }
          Type argument = arguments.next();
          Type formal = formals.next();
          if (captures
              ? argument instanceof Type.CapturedType
              : GenericsUtils.asWildcard(argument) == null) {
            symbols.put(formal.tsym, argument.tsym);
            from.append(formal);
            to.append(argument);
          }
        }
      }
    }

    /** Instantiates the bound with all collected arguments in one substitution. */
    Type apply(Type bound) {
      return from.isEmpty()
          ? bound
          : TypeSubstitutionUtils.subst(
              state.getTypes(), bound, from.toList(), to.toList(), config);
    }
  }

  /**
   * Returns the node of {@code root} that {@code steps} reach, or {@code null} where one of them
   * finds no such node.
   */
  private static @Nullable Type nodeAt(Type root, List<TypePath.Step> steps) {
    Type node = root;
    for (TypePath.Step step : steps) {
      node = TypePath.childAt(node, step.kind(), step.index());
      if (node == null) {
        return null; // diff-coverage: ignore -- the path was recorded on this type
      }
    }
    return node;
  }

  /** Returns the named class declaring {@code typeVariable}, or {@code null} if there is none. */
  private static Symbol.@Nullable ClassSymbol typeVariableOwner(
      Type.@Nullable TypeVar typeVariable) {
    if (typeVariable == null
        || !(typeVariable.tsym.owner instanceof Symbol.ClassSymbol owner)
        || owner.getSimpleName().isEmpty()) {
      return null;
    }
    return owner;
  }
}
