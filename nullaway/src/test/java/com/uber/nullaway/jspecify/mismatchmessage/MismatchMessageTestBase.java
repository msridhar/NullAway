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

package com.uber.nullaway.jspecify.mismatchmessage;

import com.google.errorprone.CompilationTestHelper;
import com.uber.nullaway.NullAwayTestsBase;
import com.uber.nullaway.generics.JSpecifyJavacConfig;
import com.uber.nullaway.generics.MismatchMessageColumns;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Compiles a {@code @NullMarked} class in JSpecify mode and compares the whole text of the generic
 * nullability diagnostic reported at one line of it.
 *
 * <p>The comparison is exact, so an expected message also states which lines the diagnostic does
 * not carry, such as a {@code note:} line. A failure prints the expected message beside every
 * diagnostic the compilation reported.
 *
 * <p>Every diagnostic a test compares must also hold the invariants {@link #checkInvariants}
 * states, whatever message the test expects.
 */
abstract class MismatchMessageTestBase extends NullAwayTestsBase {

  /** Returns a helper that runs NullAway in JSpecify mode over {@code @NullMarked} code only. */
  CompilationTestHelper makeHelper() {
    return makeTestHelperWithArgs(
        JSpecifyJavacConfig.withJSpecifyModeArgs(List.of("-XepOpt:NullAway:OnlyNullMarked=true")));
  }

  /**
   * Compiles {@code members} as the body of {@code @NullMarked class Test} and expects the line
   * after {@code // BUG: Diagnostic matches: MESSAGE} to report exactly {@code expected}.
   *
   * <p>The class imports {@code java.util.*} and the JSpecify annotations {@code NonNull}, {@code
   * NullMarked}, {@code NullUnmarked}, and {@code Nullable}. Every other line of {@code members}
   * must compile without a NullAway diagnostic.
   *
   * @param expected the message without the {@code [NullAway]} prefix and the link line, ending in
   *     a line break
   * @param members the declarations of {@code class Test}, one line of which carries the marker
   */
  void assertMessage(String expected, String members) {
    assertMessages(Map.of("MESSAGE", expected), members);
  }

  /**
   * Compiles {@code members} as the body of {@code @NullMarked class Test} and expects, for each
   * key of {@code expectedByKey}, the line after {@code // BUG: Diagnostic matches: KEY} to report
   * exactly the message mapped to that key. {@link #assertMessage} documents the rest.
   */
  void assertMessages(Map<String, String> expectedByKey, String members) {
    CompilationTestHelper helper = makeHelper();
    Set<String> violations = new LinkedHashSet<>();
    expectedByKey.forEach(
        (key, expected) -> helper.expectErrorMessage(key, new MessageIs(expected, violations)));
    AssertionError mismatch = null;
    try {
      helper.addSourceLines("Test.java", nullMarkedClass(members)).doTest();
    } catch (AssertionError e) {
      mismatch = e;
    }
    if (!violations.isEmpty()) {
      // a broken invariant usually also makes the text differ from the expected message; the
      // invariant names the defect, and the mismatch stays attached as suppressed
      AssertionError broken = new AssertionError(String.join("\n", violations));
      if (mismatch != null) {
        broken.addSuppressed(mismatch);
      }
      throw broken;
    }
    if (mismatch != null) {
      throw mismatch;
    }
  }

  /**
   * Returns the source of {@code @NullMarked class Test} with the given body and the imports {@link
   * #assertMessage} documents.
   */
  static String nullMarkedClass(String members) {
    return """
        import java.util.*;
        import org.jspecify.annotations.NonNull;
        import org.jspecify.annotations.NullMarked;
        import org.jspecify.annotations.NullUnmarked;
        import org.jspecify.annotations.Nullable;
        @NullMarked
        class Test {
        %s}
        """
        .formatted(members);
  }

  /**
   * Returns a matcher for a diagnostic whose text, without the {@code [NullAway]} prefix and the
   * link line, equals {@code expected}. The matcher throws {@link AssertionError} on a diagnostic
   * that breaks the invariants {@link #checkInvariants} states.
   */
  static Predicate<String> messageIs(String expected) {
    return new MessageIs(expected, null);
  }

  /**
   * Returns why {@code message} breaks the invariants every message holds, or an empty list where
   * it holds them all: those of {@link #checkNotes}, {@link #checkUnannotatedClassWasCompared}, and
   * {@link #checkCarets}.
   *
   * @param message the text of one diagnostic, without the {@code [NullAway]} prefix and the link
   *     line
   */
  static List<String> checkInvariants(String message) {
    List<String> violations = new ArrayList<>(checkNotes(message));
    if (message.startsWith("incompatible nullability") && !FIRST_LINE.matcher(message).find()) {
      violations.add("cannot identify the location and compared nodes in the summary:\n" + message);
    }
    violations.addAll(checkUnannotatedClassWasCompared(message));
    violations.addAll(checkCarets(message));
    return violations;
  }

  /** The location and both compared nodes on the first line. */
  private static final Pattern FIRST_LINE =
      Pattern.compile(
          "^incompatible nullability in (.*?)(?: and \\d+ other differing positions?)?: "
              + "(?:.*?; )?source has (.*?) where target requires (?:a supertype of )?(.+)");

  /** Expands the two steps a wildcard summary combines so the path checks also apply to it. */
  private static String summaryPath(Matcher first) {
    return first
        .group(1)
        .replaceFirst(
            "^(?:nested )?wildcard upper bound( for .+)?$",
            "type argument$1 -> upper bound of wildcard");
  }

  /** A {@code note:} line, without its indentation. */
  private static final Pattern NOTE = Pattern.compile("(?m)^\\s*note: (.*)$");

  /** A note that states the bound of a marked target wildcard, or of the supertype compared. */
  private static final Pattern TARGET_BOUND =
      Pattern.compile("^(?:the marked .+ in the target has|for the marked .+, NullAway uses the) ");

  /** What precedes the bound in a note on a captured wildcard. */
  private static final String CAPTURED_BOUND = " whose upper bound is ";

  /** What precedes the bound in a note on an implicit bound. */
  private static final String IMPLICIT_BOUND = " implicit upper bound ";

  /**
   * Rejects captures in bounds on either side. A source note states its bound. When the summary
   * compares a single wildcard bound directly, its nullness must agree with the explanation on the
   * corresponding side.
   */
  static List<String> checkNotes(String message) {
    List<String> violations = new ArrayList<>();
    List<String> sourceBounds = new ArrayList<>();
    List<String> targetBounds = new ArrayList<>();
    boolean numbered = false;
    String fullPath = null;
    boolean underSource = false;
    for (String line : message.split("\n")) {
      Matcher typeLine = TYPE_LINE.matcher(line);
      if (typeLine.find()) {
        underSource = typeLine.group(1).startsWith("source");
      }
      numbered |= ENTRY_PATH.matcher(line).matches();
      if (line.startsWith(PATH_PREFIX)) {
        fullPath = line.substring(PATH_PREFIX.length());
      }
      Matcher caret = CARET_ROW.matcher(line);
      Matcher note = NOTE.matcher(line);
      if (caret.matches() && caret.group(2) != null) {
        (underSource ? sourceBounds : targetBounds).add(caret.group(2));
      } else if (note.matches()) {
        String text = note.group(1);
        if (!text.contains("upper bound") || UNANNOTATED_CLASS.matcher(text).matches()) {
          continue;
        }
        String bound = statedBound(text);
        if (bound == null) {
          violations.add("a note must state the bound, got:\n" + message);
        } else {
          (TARGET_BOUND.matcher(text).find() ? targetBounds : sourceBounds).add(bound);
        }
      }
    }
    Matcher first = FIRST_LINE.matcher(message);
    boolean direct = false;
    if (!numbered && first.find()) {
      // An earlier implicit bound can hide the upper bound the summary names. In that case
      // the caret describes the outer bound and its nullness may differ from the inner one's.
      String path = fullPath != null ? fullPath : summaryPath(first);
      List<String> steps = List.of(path.split(" -> "));
      direct = steps.indexOf("upper bound of wildcard") == steps.size() - 1;
    }
    checkBounds(message, "source", sourceBounds, direct ? first.group(2) : null, violations);
    checkBounds(message, "target", targetBounds, direct ? first.group(3) : null, violations);
    return violations;
  }

  /** Checks every printed bound even when the summary omits the path or compares a nested type. */
  private static void checkBounds(
      String message,
      String side,
      List<String> bounds,
      @Nullable String compared,
      List<String> violations) {
    for (String bound : bounds) {
      if (bound.contains("capture of")) {
        violations.add("the " + side + " bound must not contain a captured type, got:\n" + message);
      }
    }
    if (compared != null
        && bounds.size() == 1
        && isTopLevelNullable(bounds.get(0)) != isTopLevelNullable(compared)) {
      violations.add(
          "the " + side + " bound must agree with the summary's nullness, got:\n" + message);
    }
  }

  /**
   * Returns the upper bound a note states, without the type parameter it names and the ending that
   * follows, or {@code null} where it states none.
   */
  private static @Nullable String statedBound(String note) {
    String lead =
        note.startsWith("for the marked ")
            ? " uses the upper bound "
            : note.contains(CAPTURED_BOUND) ? CAPTURED_BOUND : IMPLICIT_BOUND;
    int at = note.indexOf(lead);
    if (at < 0 || !note.endsWith(".")) {
      return null;
    }
    String bound = note.substring(at + lead.length(), note.length() - 1);
    int ending = bound.indexOf("; the bound is @Nullable");
    if (ending >= 0) {
      bound = bound.substring(0, ending);
    }
    return bound.replaceFirst(" \\(from [^()]+\\)$", "");
  }

  private static final String PATH_PREFIX = "    path: ";

  /** The {@code path:} line of a numbered entry. */
  private static final Pattern ENTRY_PATH = Pattern.compile("^\\s*\\d+\\. path: (.*)$");

  /** The class a note names as unannotated, which makes the bound it states {@code @Nullable}. */
  private static final Pattern UNANNOTATED_CLASS =
      Pattern.compile(
          "the bound is @Nullable because (\\p{javaJavaIdentifierPart}+) is unannotated");

  /** The class declaring the type parameter that supplies the final wildcard bound on a path. */
  private static final Pattern FINAL_BOUND_OWNER =
      Pattern.compile(
          "(?:^| -> )type argument for \\p{javaJavaIdentifierPart}+"
              + " of (\\p{javaJavaIdentifierPart}+) -> upper bound of wildcard$");

  /**
   * Returns violations of the rule for an unannotated class named in a bound note, or an empty list
   * where the note follows the rule. The mismatch must be at the final upper-bound step and the
   * note must blame the class of the type parameter reached immediately before that step. The
   * comparison aligns the source and target classes before entering their type arguments, even when
   * the source's printed class differs. The note or its source caret must state a top-level
   * {@code @Nullable} bound. A numbered note is checked against its own entry's path.
   *
   * @param message the text of one diagnostic, without the {@code [NullAway]} prefix and the link
   *     line
   */
  static List<String> checkUnannotatedClassWasCompared(String message) {
    List<String> violations = new ArrayList<>();
    String[] lines = message.split("\n", -1);
    Matcher first = FIRST_LINE.matcher(lines[0]);
    String path = first.find() ? summaryPath(first) : "";
    String sourceBound = null;
    for (String line : lines) {
      Matcher caret = CARET_ROW.matcher(line);
      if (caret.matches()) {
        if (UNANNOTATED_CLASS.matcher(line).find()) {
          violations.add("an unannotated class needs a separate note, got:\n" + message);
        }
        if (caret.group(3) != null) {
          sourceBound = caret.group(2);
        }
      }
      if (line.startsWith(PATH_PREFIX)) {
        path = line.substring(PATH_PREFIX.length());
      }
      Matcher entry = ENTRY_PATH.matcher(line);
      if (entry.matches()) {
        path = entry.group(1);
        sourceBound = null;
        continue;
      }
      Matcher note = NOTE.matcher(line);
      if (!note.matches()) {
        continue;
      }
      Matcher blamed = UNANNOTATED_CLASS.matcher(note.group(1));
      if (!blamed.find()) {
        continue;
      }
      Matcher compared = FINAL_BOUND_OWNER.matcher(path);
      if (!compared.find()) {
        violations.add(
            "a note that says the bound is @Nullable must belong to a mismatch at the upper"
                + " bound of a wildcard type argument, got:\n"
                + message);
      } else if (!compared.group(1).equals(blamed.group(1))) {
        violations.add(
            String.format(
                "a note must blame the class of the final wildcard bound, %s, but blames %s:%n%s",
                compared.group(1), blamed.group(1), message));
      }
      String bound = blamed.start() == 0 ? sourceBound : statedBound(note.group(1));
      if (bound == null || !isTopLevelNullable(bound)) {
        violations.add(
            "a note that says the bound is @Nullable must state a @Nullable bound, got:\n"
                + message);
      }
    }
    return violations;
  }

  /**
   * Whether {@code printed}, a printed type, is {@code @Nullable} at its top level, where the
   * printer puts that annotation: before a class type, before the last simple name of an inner
   * class type ({@code Outer<String>.@Nullable Inner}), or, for an array type, on its last
   * dimension, which the printer writes outermost last ({@code String @Nullable []}); an annotation
   * anywhere else in an array type is on a component.
   */
  static boolean isTopLevelNullable(String printed) {
    if (printed.endsWith("[]")) {
      return printed.endsWith(" @Nullable []");
    }
    if (printed.startsWith("@Nullable ")) {
      return true;
    }
    // a qualified name is annotated at its innermost class where the last "." outside every type
    // argument list starts ".@Nullable "
    int depth = 0;
    int last = -1;
    for (int i = 0; i < printed.length(); i++) {
      char c = printed.charAt(i);
      if (c == '<') {
        depth++;
      } else if (c == '>') {
        depth--;
      } else if (depth == 0 && c == '.') {
        last = printed.startsWith(".@Nullable ", i) ? i : -1;
      }
    }
    return last >= 0;
  }

  /**
   * Whether {@code printed}, a printed type, is an intersection: it holds {@code &} outside the
   * angle brackets of every type argument list.
   */
  private static boolean isIntersection(String printed) {
    int depth = 0;
    for (int i = 0; i < printed.length(); i++) {
      char c = printed.charAt(i);
      if (c == '<') {
        depth++;
      } else if (c == '>') {
        depth--;
      } else if (c == '&' && depth == 0) {
        return true;
      }
    }
    return false;
  }

  /** A line that prints a type: the source, the supertype of it the check compared, the target. */
  private static final Pattern TYPE_LINE =
      Pattern.compile("^    (source supertype|source|target): ");

  /** The carets, optional bound, and optional source attribution under a type line. */
  private static final Pattern CARET_ROW =
      Pattern.compile(
          "^( +[\\^ ]*\\^[\\^ ]*?)(?: implicit upper bound: (.+?)"
              + "(?: \\(from (\\p{javaJavaIdentifierPart}+ of \\p{javaJavaIdentifierPart}+)\\))?)?$");

  /** A row of mismatch numbers under a row of carets. */
  private static final Pattern NUMBER_ROW = Pattern.compile("^ +[0-9][0-9, ]*$");

  /** A run of carets in a caret row. */
  private static final Pattern CARET_RUN = Pattern.compile("\\^+");

  /** One or more entry numbers sharing a caret, including a single entry number. */
  private static final Pattern CARET_NUMBERS = Pattern.compile("[0-9]+(?:,[0-9]+)*");

  /**
   * Returns why {@code message} breaks these invariants, or an empty list where it holds them:
   *
   * <ul>
   *   <li>a {@code source supertype} line carries a caret, since a caret is what it is printed for;
   *   <li>a message with one mismatch puts at most one caret run under each type line, and in a
   *       numbered message each number appears at most once under each type line, and at most once
   *       under the two source lines together, so one position gets one mark;
   *   <li>an implicit bound follows a single caret on a bare wildcard and names its type parameter;
   *   <li>a numbered message has a {@code target} type line and a mark under it for each entry.
   *       Each group of numbers starts at the same column as a caret run in the preceding caret
   *       row. An intersection target requires the type line and has no marks yet (#2202).
   * </ul>
   *
   * @param message the text of one diagnostic, without the {@code [NullAway]} prefix and the link
   *     line
   */
  static List<String> checkCarets(String message) {
    List<String> violations = new ArrayList<>();
    String[] lines = message.split("\n", -1);
    int entries = 0;
    for (String line : lines) {
      if (ENTRY_PATH.matcher(line).matches()) {
        entries++;
      }
    }
    List<String> sourceNumbers = new ArrayList<>();
    boolean hasTargetLine = false;
    for (int i = 0; i < lines.length; i++) {
      Matcher typeLine = TYPE_LINE.matcher(lines[i]);
      if (!typeLine.find()) {
        continue;
      }
      String label = typeLine.group(1);
      hasTargetLine |= label.equals("target");
      int runs = 0;
      List<String> numbers = new ArrayList<>();
      Set<Integer> caretColumns = new LinkedHashSet<>();
      Set<String> markedNumbers = new LinkedHashSet<>();
      for (int j = i + 1; j < lines.length; j++) {
        Matcher row = CARET_ROW.matcher(lines[j]);
        if (row.matches()) {
          Matcher run = CARET_RUN.matcher(row.group(1));
          caretColumns.clear();
          while (run.find()) {
            runs++;
            caretColumns.add(run.start());
            if (row.group(2) != null
                && (entries > 0
                    || run.end() != run.start() + 1
                    || !MismatchMessageColumns.marksBareWildcard(lines[i], run.start())
                    || row.group(3) == null)) {
              violations.add("an implicit bound must follow a caret on a bare ?, got:\n" + message);
            }
          }
        } else if (NUMBER_ROW.matcher(lines[j]).matches()) {
          Matcher group = CARET_NUMBERS.matcher(lines[j]);
          while (group.find()) {
            List<String> labels = List.of(group.group().split(","));
            numbers.addAll(labels);
            if (caretColumns.contains(group.start())) {
              markedNumbers.addAll(labels);
            }
          }
        } else {
          break;
        }
      }
      if (label.equals("source supertype") && runs == 0) {
        violations.add("a source supertype line must carry a caret, got:\n" + message);
      }
      if (entries == 0 && runs > 1) {
        violations.add(
            String.format(
                "the %s line of a message with one mismatch must carry one caret run, got %d:%n%s",
                label, runs, message));
      }
      if (numbers.size() != new LinkedHashSet<>(numbers).size()) {
        violations.add(
            String.format(
                "each number must mark one position under the %s line, got %s:%n%s",
                label, numbers, message));
      }
      if (label.startsWith("source")) {
        sourceNumbers.addAll(numbers);
      } else if (isIntersection(lines[i].substring(typeLine.end()))) {
        // known gap #2202: the target line of an intersection has no caret under either component
        if (runs > 0 || !numbers.isEmpty()) {
          violations.add(
              "an intersection target has a caret or number under it (#2202), got:\n" + message);
        }
      } else {
        for (int number = 1; number <= entries; number++) {
          if (!markedNumbers.contains(Integer.toString(number))) {
            violations.add(
                String.format(
                    "entry %d must align with a caret under the target line, marked entries are"
                        + " %s:%n%s",
                    number, markedNumbers, message));
          }
        }
      }
    }
    if (entries > 0 && !hasTargetLine) {
      violations.add("a numbered message must have a target type line, got:\n" + message);
    }
    if (sourceNumbers.size() != new LinkedHashSet<>(sourceNumbers).size()) {
      violations.add(
          String.format(
              "each number must mark one position on the source lines together, got %s:%n%s",
              sourceNumbers, message));
    }
    return violations;
  }

  /**
   * Matches one diagnostic text exactly. Error Prone prints the matcher when no diagnostic on the
   * marked line matches it, so {@link #toString} is the expected message. What {@link
   * #checkInvariants} finds wrong in a diagnostic it is shown goes to {@code violations}, and where
   * that is {@code null}, fails the test at once.
   */
  private record MessageIs(String expected, @Nullable Set<String> violations)
      implements Predicate<String> {

    private static final String PREFIX = "[NullAway] ";
    private static final String LINK_LINE = "    (see http://t.uber.com/nullaway )";

    @Override
    public boolean test(String diagnostic) {
      if (!diagnostic.startsWith(PREFIX)) {
        return false;
      }
      if (!diagnostic.endsWith(LINK_LINE)) {
        return false;
      }
      int link = diagnostic.length() - LINK_LINE.length();
      String message = diagnostic.substring(PREFIX.length(), link);
      List<String> broken = checkInvariants(message);
      if (violations != null) {
        violations.addAll(broken);
      } else if (!broken.isEmpty()) {
        throw new AssertionError(String.join("\n", broken));
      }
      return message.equals(expected);
    }

    @Override
    public String toString() {
      return "the message\n" + expected;
    }
  }
}
