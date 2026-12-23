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

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.Test;

/** Checks that shared wildcard comparisons keep the positions of their visible occurrences. */
public class SharedComparisonTests extends MismatchMessageTestBase {

  @Test
  public void repeatedTypeArgumentsMarkBothPositions() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of List and 1 other differing position: source has @Nullable Object where target requires Object
            source: Box<Pair<List<?>, List<?>>>
                                  ^        ^
                                  1        2
            target: Box<? extends Pair<List<? extends Object>, List<? extends Object>>>
                                                      ^^^^^^                  ^^^^^^
                                                      1                       2
         \s
            1. path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for E of List -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from E of List).
         \s
            2. path: type argument for T of Box -> upper bound of wildcard -> type argument for B of Pair -> type argument for E of List -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from E of List).
        """,
        """
        interface Pair<A, B> {}
        interface Box<T> {}
        static <X> Box<Pair<X, X>> expand(X x) { throw new RuntimeException(); }
        static <X> void take(Box<? extends Pair<X, X>> b) {}
        void test(List<?> l) {
          // BUG: Diagnostic matches: MESSAGE
          Test.<List<? extends Object>>take(Test.<List<?>>expand(l));
        }
        """);
  }

  @Test
  public void aSharedLowerBoundExplainsEachTargetPosition() {
    assertMessage(
        """
        incompatible nullability in nested wildcard lower bound for E of List and 1 other differing position: source has String where target requires a supertype of @Nullable String
            source: Box<Pair<List<? super String>, List<? super String>>>
                                          ^^^^^^                ^^^^^^
                                          1                     2
            target: Box<? extends Pair<List<? super @Nullable String>, List<? super @Nullable String>>>
                                                    ^^^^^^^^^^^^^^^^                ^^^^^^^^^^^^^^^^
                                                    1                               2
         \s
            1. path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for E of List -> lower bound of wildcard
               source: String
               target: a supertype of @Nullable String
               reason: ? super @Nullable String requires a type argument that allows null, which String does not.
         \s
            2. path: type argument for T of Box -> upper bound of wildcard -> type argument for B of Pair -> type argument for E of List -> lower bound of wildcard
               source: String
               target: a supertype of @Nullable String
               reason: ? super @Nullable String requires a type argument that allows null, which String does not.
        """,
        """
        interface Pair<A, B> {}
        interface Box<T> {}
        static <X> Box<Pair<X, X>> expand(X x) { throw new RuntimeException(); }
        static <X> void take(Box<? extends Pair<X, X>> b) {}
        void test(List<? super String> l) {
          // BUG: Diagnostic matches: MESSAGE
          Test.<List<? super @Nullable String>>take(Test.<List<? super String>>expand(l));
        }
        """);
  }

  @Test
  public void rebuiltTypesWithDifferentNullnessDoNotShareAComparison() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of W: source has @Nullable List<String> where target requires List<String>
            source: Box<Pair<W<List<String>>, W<@Nullable List<String>>>>
                                                ^^^^^^^^^^^^^^^^^^^^^^
            target: Box<? extends Pair<? extends W<? extends List<String>>, ? extends W<? extends List<String>>>>
                                                                                                  ^^^^^^^^^^^^
        """,
        """
        interface Pair<A, B> {}
        interface Box<T> {}
        interface W<E extends @Nullable Object> {}
        static <X> void take(Box<? extends Pair<? extends X, ? extends X>> value) {}
        void test(Box<Pair<W<List<String>>, W<@Nullable List<String>>>> source) {
          // BUG: Diagnostic matches: MESSAGE
          Test.<W<? extends List<String>>>take(source);
        }
        """);
  }

  @Test
  public void repeatedArgumentsInsideAWildcardBoundMarkBothPositions() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of List and 1 other differing position: source has @Nullable Object where target requires Object
            source: Envelope<Box<Pair<List<?>, List<?>>>>
                                           ^        ^
                                           1        2
            target: Envelope<? extends Box<? extends Pair<List<? extends Object>, List<? extends Object>>>>
                                                                         ^^^^^^                  ^^^^^^
                                                                         1                       2
         \s
            1. path: type argument for T of Envelope -> upper bound of wildcard -> type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for E of List -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from E of List).
         \s
            2. path: type argument for T of Envelope -> upper bound of wildcard -> type argument for T of Box -> upper bound of wildcard -> type argument for B of Pair -> type argument for E of List -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from E of List).
        """,
        """
        interface Pair<A, B> {}
        interface Box<T> {}
        interface Envelope<T> {}
        static <X> Envelope<Box<Pair<X, X>>> expand(X x) { throw new RuntimeException(); }
        static <X> void take(Envelope<? extends Box<? extends Pair<X, X>>> b) {}
        void test(List<?> l) {
          // BUG: Diagnostic matches: MESSAGE
          Test.<List<? extends Object>>take(Test.<List<?>>expand(l));
        }
        """);
  }

  @Test
  public void bothSourcePositionsAreMarkedWhenTheTargetHidesTheBound() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of W and 2 other differing positions: source has @Nullable String where target requires String
            source: Box<W<? extends @Nullable String>, capture of ? extends Pair<W<? extends @Nullable String>, W<? extends @Nullable String>>>
                                    ^^^^^^^^^^^^^^^^                                         ^^^^^^^^^^^^^^^^               ^^^^^^^^^^^^^^^^
                                    1                                                        2                              3
            target: Box<W<? extends String>, ?>
                                    ^^^^^^   ^
                                    1        2,3
         \s
            1. path: type argument for X of Box -> type argument for E of W -> upper bound of wildcard
               source: @Nullable String
               target: String
         \s
            2. path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for E of W -> upper bound of wildcard
               source: @Nullable String
               target: String
               note: the marked ? in the target has implicit upper bound Pair<W<? extends String>, W<? extends String>> (from T of Box).
         \s
            3. path: type argument for T of Box -> upper bound of wildcard -> type argument for B of Pair -> type argument for E of W -> upper bound of wildcard
               source: @Nullable String
               target: String
        """,
        """
        interface Pair<A, B> {}
        interface Box<X, T extends Pair<X, X>> {}
        interface W<E extends @Nullable Object> {}
        static <X> Box<X, ? extends Pair<X, X>> expand(X x) { throw new RuntimeException(); }
        static <X> void take(Box<X, ?> b) {}
        void test(W<? extends @Nullable String> w) {
          // BUG: Diagnostic matches: MESSAGE
          Test.<W<? extends String>>take(Test.<W<? extends @Nullable String>>expand(w));
        }
        """);
  }

  @Test
  public void sharedComparisonMarksTheSameResolvedPositionsOnce() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for X of W and 1 other differing position: source has @Nullable Object where target requires Object
            source: Box<W<?>, Dup<W<?>>>
                          ^         ^
                          1         2
            target: Box<W<? extends Object>, ?>
                                    ^^^^^^   ^
                                    1        2
         \s
            1. path: type argument for X of Box -> type argument for X of W -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from X of W).
         \s
            2. path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for X of W -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: the marked ? in the source has implicit upper bound @Nullable Object (from X of W).
               note: the marked ? in the target has implicit upper bound Pair<W<? extends Object>, W<? extends Object>> (from T of Box).
        """,
        """
        interface W<X extends @Nullable Object> {}
        interface Pair<A, B> {}
        interface Dup<X> extends Pair<X, X> {}
        interface Box<X, T extends Pair<X, X>> {}
        void take(Box<W<? extends Object>, ?> target) {}
        void test(Box<W<?>, Dup<W<?>>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void differentTracksThatLoseTheWrittenSourceMarkCountOnce() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: Box<W<? extends List<String>>, Pair<Sub<String>, Sub<Integer>>>
            target: Box<W<? extends List<String>>, ?>
                                                   ^ implicit upper bound: Pair<? extends W<? extends List<String>>, ? extends W<? extends List<String>>> (from T of Box)
            path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> type argument for E of W -> upper bound of wildcard -> type argument for E of List
        """,
        """
        interface Pair<A, B> {}
        interface Box<X, T extends Pair<? extends X, ? extends X>> {}
        interface W<E extends @Nullable Object> {}
        interface Sub<P> extends W<List<@Nullable String>> {}
        void take(Box<W<? extends List<String>>, ?> target) {}
        void test(Box<W<? extends List<String>>, Pair<Sub<String>, Sub<Integer>>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void substitutedAndWrittenBoundsReportTheSamePositions() {
    String bothPositions =
        """
        incompatible nullability in nested wildcard upper bound for T of W and 1 other differing position: source has @Nullable String where target requires String
            source: List<Dup<W<@Nullable String>>>
                               ^^^^^^^^^^^^^^^^
                               1,2
            target: List<? extends Pair<? extends W<? extends String>, ? extends W<? extends String>>>
                                                              ^^^^^^                         ^^^^^^
                                                              1                              2
         \s
            1. path: type argument for E of List -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> type argument for T of W -> upper bound of wildcard
               source: @Nullable String
               target: String
         \s
            2. path: type argument for E of List -> upper bound of wildcard -> type argument for B of Pair -> upper bound of wildcard -> type argument for T of W -> upper bound of wildcard
               source: @Nullable String
               target: String
        """;
    assertMessages(
        Map.of(
            "SUBSTITUTED",
            bothPositions,
            "WRITTEN",
            bothPositions,
            "SECOND_ONLY",
            """
            incompatible nullability in nested wildcard upper bound for T of W: source has @Nullable String where target requires String
                source: List<Dup<W<@Nullable String>>>
                                   ^^^^^^^^^^^^^^^^
                target: List<? extends Pair<?, ? extends W<? extends String>>>
                                                                     ^^^^^^
            """,
            "WRAPPED",
            """
            incompatible nullability in nested wildcard upper bound for T of W and 1 other differing position: source has @Nullable String where target requires String
                source: Map<Integer, Dup<W<@Nullable String>>>
                                           ^^^^^^^^^^^^^^^^
                                           1,2
                target: Map<Integer, ? extends Pair<? extends W<? extends String>, ? extends W<? extends String>>>
                                                                          ^^^^^^                         ^^^^^^
                                                                          1                              2
             \s
                1. path: type argument for V of Map -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> type argument for T of W -> upper bound of wildcard
                   source: @Nullable String
                   target: String
             \s
                2. path: type argument for V of Map -> upper bound of wildcard -> type argument for B of Pair -> upper bound of wildcard -> type argument for T of W -> upper bound of wildcard
                   source: @Nullable String
                   target: String
            """),
        """
        static class W<T extends @Nullable Object> {}
        static class Pair<A extends @Nullable Object, B extends @Nullable Object> {}
        static class Dup<T extends @Nullable Object> extends Pair<T, T> {}
        static <X> void accept(List<? extends Pair<? extends X, ? extends X>> arg) {}
        static <X> void acceptSecond(List<? extends Pair<?, ? extends X>> arg) {}
        static void acceptWritten(
            List<? extends Pair<? extends W<? extends String>, ? extends W<? extends String>>> arg) {}
        static <X> void acceptWrapped(Map<Integer, ? extends Pair<? extends X, ? extends X>> arg) {}
        void substituted(List<Dup<W<@Nullable String>>> value) {
          // BUG: Diagnostic matches: SUBSTITUTED
          Test.<W<? extends String>>accept(value);
        }
        void secondOnly(List<Dup<W<@Nullable String>>> value) {
          // BUG: Diagnostic matches: SECOND_ONLY
          Test.<W<? extends String>>acceptSecond(value);
        }
        void written(List<Dup<W<@Nullable String>>> value) {
          // BUG: Diagnostic matches: WRITTEN
          acceptWritten(value);
        }
        void wrapped(Map<Integer, Dup<W<@Nullable String>>> value) {
          // BUG: Diagnostic matches: WRAPPED
          Test.<W<? extends String>>acceptWrapped(value);
        }
        """);
  }

  @Test
  public void explicitAndSubstitutedWildcardsIdentifyOneHiddenPosition() {
    String message =
        """
        incompatible nullability in nested wildcard upper bound for X of W: source has @Nullable Object where target requires Object
            source: Box<W<? extends Object>, W<? extends Object>, Dup<W<?>>>
                                                                        ^ implicit upper bound: @Nullable Object (from X of W)
            target: Box<W<? extends Object>, W<? extends Object>, ?>
                                                                  ^ implicit upper bound: Pair<W<? extends Object>, W<? extends Object>> (from T of Box)
            path: type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> type argument for X of W -> upper bound of wildcard
        """;
    assertMessages(
        Map.of("SUBSTITUTED", message, "WRITTEN", message, "ASSIGNMENT", message),
        """
        interface W<X extends @Nullable Object> {}
        interface Pair<A, B> {}
        interface Dup<X> extends Pair<X, X> {}
        interface Box<X, Y, T extends Pair<X, Y>> {}
        static <Z> void take(Box<Z, Z, ?> target) {}
        static void written(Box<W<? extends Object>, W<? extends Object>, ?> target) {}
        void substituted(Box<W<? extends Object>, W<? extends Object>, Dup<W<?>>> source) {
          // BUG: Diagnostic matches: SUBSTITUTED
          Test.<W<? extends Object>>take(source);
        }
        void explicit(Box<W<? extends Object>, W<? extends Object>, Dup<W<?>>> source) {
          // BUG: Diagnostic matches: WRITTEN
          written(source);
        }
        void assignment(Box<W<? extends Object>, W<? extends Object>, Dup<W<?>>> source) {
          // BUG: Diagnostic matches: ASSIGNMENT
          Box<W<? extends Object>, W<? extends Object>, ?> target = source;
        }
        """);
  }

  @Test
  public void nestedWildcardConstraintsSeparateOtherwiseIdenticalArguments() {
    assertMessages(
        Map.of(
            "SECOND",
                """
                incompatible nullability in nested wildcard upper bound for E of W: source has @Nullable String where target requires String
                    source: Box<Pair<W<? extends String>, W<? extends @Nullable String>>>
                                                                      ^^^^^^^^^^^^^^^^
                    target: Box<? extends Pair<? extends W<? extends String>, ? extends W<? extends String>>>
                                                                                                    ^^^^^^
                """,
            "FIRST",
                """
                incompatible nullability in nested wildcard upper bound for E of W: source has @Nullable String where target requires String
                    source: Box<Pair<W<? extends @Nullable String>, W<? extends String>>>
                                                 ^^^^^^^^^^^^^^^^
                    target: Box<? extends Pair<? extends W<? extends String>, ? extends W<? extends String>>>
                                                                     ^^^^^^
                """),
        """
        interface Pair<A, B> {}
        interface Box<T> {}
        interface W<E extends @Nullable Object> {}
        static <X> void take(Box<? extends Pair<? extends X, ? extends X>> value) {}
        void nullableSecond(Box<Pair<W<? extends String>, W<? extends @Nullable String>>> source) {
          // BUG: Diagnostic matches: SECOND
          Test.<W<? extends String>>take(source);
        }
        void nullableFirst(Box<Pair<W<? extends @Nullable String>, W<? extends String>>> source) {
          // BUG: Diagnostic matches: FIRST
          Test.<W<? extends String>>take(source);
        }
        """);
  }

  @Test
  public void concreteLowerBoundComparisonsKeepBothReasons() {
    makeHelper()
        .expectErrorMessage(
            "BOTH",
            diagnostic -> {
              com.google.common.truth.Truth.assertThat(diagnostic)
                  .contains("and 1 other differing position:");
              com.google.common.truth.Truth.assertThat(
                      diagnostic
                          .lines()
                          .filter(line ->
                              line.contains(
                                  "reason: the target's ? super bound List<?> must be a subtype of List<? extends Object>."))
                          .count())
                  .isEqualTo(2);
              return true;
            })
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B> {}
                interface Box<T> {}
                static <X> void take(Box<? extends Pair<? extends X, ? extends X>> b) {}
                void concrete(Box<Pair<List<List<? extends Object>>, List<List<? extends Object>>>> value) {
                  // BUG: Diagnostic matches: BOTH
                  Test.<List<? super List<?>>>take(value);
                }
                """))
        .doTest();
  }

  /** Matches all the numbered paths in order, including their total before truncation. */
  private static Predicate<String> paths(String... expected) {
    return new NumberedPaths(expected.length, List.of(expected));
  }

  private record NumberedPaths(int total, List<String> expected) implements Predicate<String> {
    @Override
    public boolean test(String message) {
      return message.contains(" and " + (total - 1) + " other differing position")
          && message
              .lines()
              .filter(line -> line.contains(". path: "))
              .map(line -> line.substring(line.indexOf(". path: ") + 8))
              .toList()
              .equals(expected);
    }
  }

  @Test
  public void aWildcardRetainsRejectionsFromFreshCachedAndIntersectionComparisons() {
    String first = "type argument for A of P -> ";
    String second = "type argument for B of P -> ";
    String upper = "upper bound of wildcard -> ";
    String element = "type argument for E of List";
    String nested = element + " -> " + upper + element + " -> " + element;
    String x = "type argument for X of I";
    String bound = "type argument for T of I -> " + upper + element;
    makeHelper()
        .expectErrorMessage("FRESH", paths(first + nested, second + upper + nested))
        .expectErrorMessage(
            "CACHED",
            paths(first + element, second + first + nested, second + second + upper + nested))
        .expectErrorMessage(
            "INTERSECTION",
            paths(first + x, first + bound, second + upper + x, second + upper + bound))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface P<A extends @Nullable Object, B extends @Nullable Object> {}
                void fresh(P<List<? extends List<List<@Nullable String>>>,
                    ? extends List<? extends List<List<@Nullable String>>>> s) {
                  // BUG: Diagnostic matches: FRESH
                  P<List<? extends List<List<String>>>, ? extends List<? extends List<List<String>>>> t = s;
                }
                void cached(P<List<@Nullable String>, P<List<? extends List<List<@Nullable String>>>,
                    ? extends List<? extends List<List<@Nullable String>>>>> s) {
                  // BUG: Diagnostic matches: CACHED
                  P<List<String>, P<List<? extends List<List<String>>>, ? extends List<? extends List<List<String>>>>> t = s;
                }
                interface Mark {}
                interface I<X extends @Nullable Object, T extends List<X> & Mark> {}
                void intersection(P<I<@Nullable String, ?>, ? extends I<@Nullable String, ?>> s) {
                  // BUG: Diagnostic matches: INTERSECTION
                  P<I<String, ?>, ? extends I<String, ?>> t = s;
                }
                """))
        .doTest();
  }

  @Test
  public void recursiveSiblingsKeepBothPositionsInEitherOrder() {
    String a = "type argument for A of P -> ";
    String b = "type argument for B of P -> ";
    String upper = "upper bound of wildcard -> ";
    String list = "type argument for E of List -> ";
    String x = "type argument for X of A";
    String t = "type argument for T of A -> " + upper + a + x;
    makeHelper()
        .expectErrorMessage("FIRST", paths(a + upper + x, a + upper + t, b + x, b + t))
        .expectErrorMessage("LAST", paths(a + x, a + t, b + upper + x, b + upper + t))
        .expectErrorMessage(
            "LIST_FIRST",
            paths(list + a + upper + x, list + a + upper + t, list + b + x, list + b + t))
        .expectErrorMessage(
            "LIST_LAST",
            paths(list + a + x, list + a + t, list + b + upper + x, list + b + upper + t))
        .expectErrorMessage("PAIR", paths(a + upper + x, a + upper + t, b + a + x, b + a + t))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface P<A extends @Nullable Object, B extends @Nullable Object> {}
                interface A<X extends @Nullable Object, T extends P<A<X, ?>, String>> {}
                void wildcardFirst(P<? extends A<@Nullable String, ?>, A<@Nullable String, ?>> s) {
                  // BUG: Diagnostic matches: FIRST
                  P<? extends A<String, ?>, A<String, ?>> t = s;
                }
                void wildcardLast(P<A<@Nullable String, ?>, ? extends A<@Nullable String, ?>> s) {
                  // BUG: Diagnostic matches: LAST
                  P<A<String, ?>, ? extends A<String, ?>> t = s;
                }
                void listFirst(List<P<? extends A<@Nullable String, ?>, A<@Nullable String, ?>>> s) {
                  // BUG: Diagnostic matches: LIST_FIRST
                  List<P<? extends A<String, ?>, A<String, ?>>> t = s;
                }
                void listLast(List<P<A<@Nullable String, ?>, ? extends A<@Nullable String, ?>>> s) {
                  // BUG: Diagnostic matches: LIST_LAST
                  List<P<A<String, ?>, ? extends A<String, ?>>> t = s;
                }
                void nestedPair(P<? extends A<@Nullable String, ?>, P<A<@Nullable String, ?>, String>> s) {
                  // BUG: Diagnostic matches: PAIR
                  P<? extends A<String, ?>, P<A<String, ?>, String>> t = s;
                }
                """))
        .doTest();
  }

  @Test
  public void unrelatedAnnotationsPreserveSharedAndIndependentPositions() {
    String box = "type argument for T of Box -> upper bound of wildcard -> ";
    String a = "type argument for A of Pair";
    String b = "type argument for B of Pair";
    String element = " -> type argument for E of List";
    makeHelper()
        .expectErrorMessage("SHARED", singlePath(box + a + element))
        .expectErrorMessage("DEEP_SHARED", singlePath(box + a + element + element))
        .expectErrorMessage("FIXED", paths(box + a + element, box + b + element))
        .expectErrorMessage("WRAP", paths(box + a + element + element, box + b + element + element))
        .expectErrorMessage("PLAIN", paths(box + a, box + b))
        .expectErrorMessage("LEFT", singlePath(box + a + element))
        .expectErrorMessage("RIGHT", singlePath(box + b + element))
        .expectErrorMessage(
            "FIVE",
            paths(
                "type argument for T of Many -> upper bound of wildcard -> " + a + element,
                "type argument for A of Many",
                "type argument for B of Many",
                "type argument for C of Many",
                "type argument for D of Many"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) @interface Mark {}
                interface Pair<A extends @Nullable Object, B extends @Nullable Object> {}
                interface Box<X, Y, T extends Pair<X, Y>> {}
                interface Dup<X> extends Pair<X, X> {}
                interface Fixed extends Pair<List<@Nullable String>, List<@Nullable String>> {}
                interface Wrap extends Pair<List<List<@Nullable String>>, List<List<@Nullable String>>> {}
                interface Plain extends Pair<@Nullable String, @Nullable String> {}
                interface Left extends Pair<List<@Nullable String>, List<String>> {}
                interface Right extends Pair<List<String>, List<@Nullable String>> {}
                void shared(Box<List<String>, List<String>, Dup<List<@Nullable String>>> s) {
                  // BUG: Diagnostic matches: SHARED
                  Box<List<String>, List<String>, ?> a = s;
                  // BUG: Diagnostic matches: SHARED
                  Box<List<String>, List<@Mark String>, ?> b = s;
                }
                void deepShared(Box<List<List<String>>, List<List<String>>, Dup<List<List<@Nullable String>>>> s) {
                  // BUG: Diagnostic matches: DEEP_SHARED
                  Box<List<List<String>>, List<List<String>>, ?> a = s;
                  // BUG: Diagnostic matches: DEEP_SHARED
                  Box<List<List<String>>, List<List<@Mark String>>, ?> b = s;
                }
                void independent(Box<List<String>, List<String>, Fixed> s) {
                  // BUG: Diagnostic matches: FIXED
                  Box<List<String>, List<String>, ?> a = s;
                  // BUG: Diagnostic matches: FIXED
                  Box<List<String>, List<@Mark String>, ?> b = s;
                }
                void wrapped(Box<List<List<String>>, List<List<String>>, Wrap> s) {
                  // BUG: Diagnostic matches: WRAP
                  Box<List<List<String>>, List<List<String>>, ?> a = s;
                }
                void plain(Box<String, String, Plain> s) {
                  // BUG: Diagnostic matches: PLAIN
                  Box<String, String, ?> a = s;
                }
                void left(Box<List<String>, List<String>, Left> s) {
                  // BUG: Diagnostic matches: LEFT
                  Box<List<String>, List<String>, ?> a = s;
                }
                void right(Box<List<String>, List<String>, Right> s) {
                  // BUG: Diagnostic matches: RIGHT
                  Box<List<String>, List<String>, ?> a = s;
                }
                interface Many<X, Y, T extends Pair<X, Y>, A extends @Nullable Object, B extends @Nullable Object,
                    C extends @Nullable Object, D extends @Nullable Object> {}
                void atLimit(Many<List<String>, List<String>, Dup<List<@Nullable String>>,
                    @Nullable String, @Nullable String, @Nullable String, @Nullable Integer> s) {
                  // BUG: Diagnostic matches: FIVE
                  Many<List<String>, List<String>, ?, String, String, String, Integer> a = s;
                  // BUG: Diagnostic matches: FIVE
                  Many<List<String>, List<@Mark String>, ?, String, String, String, Integer> b = s;
                }
                """))
        .doTest();
  }

  /** Matches one position inside an implicit bound and no numbered entries. */
  private static Predicate<String> singlePath(String path) {
    return message ->
        !message.contains("other differing position") && message.contains("path: " + path + "\n");
  }

  @Test
  public void implicitBoundsDistinguishIndependentParametersOfTheSameNestedType() {
    String x = "type argument for X of Box";
    String y = "type argument for Y of Box";
    String bound = "type argument for T of Box -> upper bound of wildcard -> type argument for ";
    String element = " of Pair -> type argument for E of List";
    String nested =
        "type argument for T of Nested -> upper bound of wildcard -> type argument for ";
    String cell =
        " of Pair -> type argument for F of Cell -> upper bound of wildcard -> type argument for E of List";
    makeHelper()
        .expectErrorMessage(
            "LOWER",
            paths(
                "type argument for X of Lower",
                "type argument for Y of Lower",
                "type argument for T of Lower -> upper bound of wildcard -> type argument for A"
                    + element
                    + " -> lower bound of wildcard",
                "type argument for T of Lower -> upper bound of wildcard -> type argument for B"
                    + element
                    + " -> lower bound of wildcard"))
        .expectErrorMessage(
            "NESTED",
            new NumberedPaths(
                6,
                List.of(
                    "type argument for X of Nested",
                    "type argument for Y of Nested",
                    nested + "A of Pair -> type argument for E of Cell",
                    nested + "A" + cell,
                    nested + "B of Pair -> type argument for E of Cell")))
        .expectErrorMessage(
            "ARGUMENTS",
            paths(
                "type argument for X of Args -> type argument for E of List",
                "type argument for Y of Args -> type argument for E of List",
                "type argument for T of Args -> upper bound of wildcard -> type argument for A"
                    + element,
                "type argument for T of Args -> upper bound of wildcard -> type argument for B"
                    + element))
        .expectErrorMessage(
            "INDEPENDENT", paths(x, y, bound + "A" + element, bound + "B" + element))
        .expectErrorMessage(
            "SHARED",
            paths(
                "type argument for X of Shared",
                "type argument for T of Shared -> upper bound of wildcard -> type argument for A"
                    + element))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) @interface Mark {}
                interface Pair<A, B> {}
                interface Box<X extends @Nullable Object, Y extends @Nullable Object,
                    T extends Pair<List<X>, List<Y>>> {}
                interface Shared<X extends @Nullable Object, T extends Pair<List<X>, List<X>>> {}
                interface Lower<X extends @Nullable Object, Y extends @Nullable Object,
                    T extends Pair<List<? super X>, List<? super Y>>> {}
                void lower(Lower<String, String, ?> s) {
                  // BUG: Diagnostic matches: LOWER
                  Lower<@Nullable String, @Nullable String, ?> t = s;
                }
                interface Args<X, Y, T extends Pair<X, Y>> {}
                void substitutedLists(Args<List<@Nullable String>, List<@Nullable String>, ?> s) {
                  // BUG: Diagnostic matches: ARGUMENTS
                  Args<List<String>, List<String>, ?> t = s;
                }
                interface Cell<E extends @Nullable Object, F extends List<E>> {}
                interface Nested<X extends @Nullable Object, Y extends @Nullable Object,
                    T extends Pair<Cell<X, ?>, Cell<Y, ?>>> {}
                void nested(Nested<@Nullable String, @Nullable String, ?> s) {
                  // BUG: Diagnostic matches: NESTED
                  Nested<String, String, ?> t = s;
                }
                void separate(Box<@Nullable String, @Nullable String, ?> s) {
                  // BUG: Diagnostic matches: INDEPENDENT
                  Box<String, String, ?> t = s;
                }
                void unrelatedMarker(Box<@Nullable String, @Nullable String, ?> s) {
                  // BUG: Diagnostic matches: INDEPENDENT
                  Box<String, @Mark String, ?> t = s;
                }
                void shared(Shared<@Nullable String, ?> s) {
                  // BUG: Diagnostic matches: SHARED
                  Shared<String, ?> t = s;
                }
                """))
        .doTest();
  }

  @Test
  public void substitutedArgumentsKeepTheirOwnPositionsInsideImplicitBounds() {
    String pair = "type argument for ";
    String element = " of Pair -> type argument for E of List";
    String direct = "type argument for X of Direct -> ";
    String hidden = "type argument for T of Direct -> upper bound of wildcard -> ";
    String x = "type argument for X of Args -> ";
    String y = "type argument for Y of Args -> ";
    String e = "type argument for E of Cell";
    String f =
        "type argument for F of Cell -> upper bound of wildcard -> type argument for E of List";
    makeHelper()
        .expectErrorMessage(
            "FORWARDED",
            paths(
                "type argument for X of Forwarded -> type argument for E of List",
                "type argument for T of Forwarded -> upper bound of wildcard -> type argument for A of Pair -> type argument for E of List"))
        .expectErrorMessage(
            "DIRECT",
            paths(
                direct + pair + "A" + element,
                direct + pair + "B" + element,
                hidden + pair + "A" + element,
                hidden + pair + "B" + element))
        .expectErrorMessage(
            "CELLS",
            new NumberedPaths(
                8,
                List.of(
                    x + e,
                    x + f,
                    y + e,
                    y + f,
                    "type argument for T of Args -> upper bound of wildcard -> type argument for A of Pair -> "
                        + e)))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) @interface Mark {}
                interface Pair<A, B> {}
                interface Forwarded<X, T extends Pair<X, ? extends X>> {}
                void forwarded(Forwarded<List<@Nullable String>, ?> s) {
                  // BUG: Diagnostic matches: FORWARDED
                  Forwarded<List<String>, ?> t = s;
                }
                interface Direct<X, T extends X> {}
                void pair(Direct<Pair<List<@Nullable String>, List<@Nullable String>>, ?> s) {
                  // BUG: Diagnostic matches: DIRECT
                  Direct<Pair<List<String>, List<String>>, ?> t = s;
                  // BUG: Diagnostic matches: DIRECT
                  Direct<Pair<List<String>, List<@Mark String>>, ?> marked = s;
                }
                interface Cell<E extends @Nullable Object, F extends List<E>> {}
                interface Args<X, Y, T extends Pair<X, Y>> {}
                void cells(Args<Cell<@Nullable String, ?>, Cell<@Nullable String, ?>, ?> s) {
                  // BUG: Diagnostic matches: CELLS
                  Args<Cell<String, ?>, Cell<String, ?>, ?> t = s;
                  // BUG: Diagnostic matches: CELLS
                  Args<Cell<String, ?>, Cell<@Mark String, ?>, ?> marked = s;
                }
                """))
        .doTest();
  }

  @Test
  public void forwardedArgumentsInSubstitutedBoundsCountOnce() {
    String upper = " -> upper bound of wildcard -> ";
    String visible = "type argument for X of Direct" + upper;
    String hidden = "type argument for T of Direct" + upper;
    String a = "type argument for A of Pair";
    String b = "type argument for B of Pair";
    String element = " -> type argument for E of List";
    makeHelper()
        .expectErrorMessage("LEAF", paths(visible + a, visible + b, hidden + a))
        .expectErrorMessage(
            "DUP", paths(visible + a + element, visible + b + element, hidden + a + element))
        .expectErrorMessage(
            "DEEP",
            paths(
                visible + a + upper + a + element,
                visible + a + upper + b + element,
                visible + b + upper + a + element,
                visible + b + upper + b + element,
                hidden + a + upper + a + element))
        .expectErrorMessage(
            "PAIR",
            paths(
                visible + a + element,
                visible + b + element,
                hidden + a + element,
                hidden + b + element))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) @interface Mark {}
                interface Pair<A extends @Nullable Object, B extends @Nullable Object> {}
                interface Dup<E extends @Nullable Object> extends Pair<E, E> {}
                interface Direct<X, T extends X> {}
                void leaf(Direct<Dup<@Nullable String>, ?> s) {
                  // BUG: Diagnostic matches: LEAF
                  Direct<? extends Pair<String, String>, ?> t = s;
                }
                void forwarded(Direct<Dup<List<@Nullable String>>, ?> s) {
                  // BUG: Diagnostic matches: DUP
                  Direct<? extends Pair<List<String>, List<String>>, ?> t = s;
                  // BUG: Diagnostic matches: DUP
                  Direct<? extends Pair<List<String>, List<@Mark String>>, ?> marked = s;
                }
                void nested(Direct<Dup<Dup<List<@Nullable String>>>, ?> s) {
                  // BUG: Diagnostic matches: DEEP
                  Direct<? extends Pair<? extends Pair<List<String>, List<String>>, ? extends Pair<List<String>, List<String>>>, ?> t = s;
                  // BUG: Diagnostic matches: DEEP
                  Direct<? extends Pair<? extends Pair<List<String>, List<String>>, ? extends Pair<List<String>, List<@Mark String>>>, ?> marked = s;
                }
                void independent(Direct<Pair<List<@Nullable String>, List<@Nullable String>>, ?> s) {
                  // BUG: Diagnostic matches: PAIR
                  Direct<? extends Pair<List<String>, List<String>>, ?> t = s;
                  // BUG: Diagnostic matches: PAIR
                  Direct<? extends Pair<List<String>, List<@Mark String>>, ?> marked = s;
                }
                """))
        .doTest();
  }

  @Test
  public void aProjectedWildcardUsesTheParametersOfTheSourceDeclaration() {
    String x = "type argument for X of Box";
    String y = "type argument for Y of Box";
    String hidden = "type argument for T of Box -> upper bound of wildcard -> type argument for ";
    String element = " of Pair -> type argument for E of List";
    String visible = "type argument for V of Direct -> upper bound of wildcard -> ";
    String implicit = "type argument for W of Direct -> upper bound of wildcard -> ";
    String first = hidden + "A" + element;
    String cell =
        "type argument for T of Nested -> upper bound of wildcard -> type argument for A of Pair -> ";
    makeHelper()
        .expectErrorMessage(
            "CELL",
            paths(
                    "type argument for X of Nested",
                    "type argument for Y of Nested",
                    cell + "type argument for E of Cell",
                    cell
                        + "type argument for F of Cell -> upper bound of wildcard -> type argument for E of List")
                .and(message ->
                    message.contains(
                            "note: the marked ? in the source has implicit upper bound"
                                + " Pair<Cell<@Nullable String, ?>, Cell<@Nullable String, ?>>"
                                + " (from T of Cells).")
                        && message.contains(
                            "note: the marked ? in the target has implicit upper bound"
                                + " Pair<Cell<String, ?>, Cell<String, ?>> (from T of Nested).")))
        .expectErrorMessage(
            "NESTED",
            paths(visible + x, visible + y, visible + first, implicit + x, implicit + first))
        .expectErrorMessage("SHARED", paths(x, y, hidden + "A" + element))
        .expectErrorMessage("SEPARATE", paths(x, y, hidden + "A" + element, hidden + "B" + element))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE) @interface Mark {}
                interface Pair<A, B> {}
                interface Box<X extends @Nullable Object, Y extends @Nullable Object,
                    T extends Pair<List<X>, List<Y>>> {}
                interface Sub<K extends @Nullable Object, T extends Pair<List<K>, List<K>>>
                    extends Box<K, K, T> {}
                interface Separate<K extends @Nullable Object, V extends @Nullable Object,
                    T extends Pair<List<K>, List<V>>> extends Box<K, V, T> {}
                interface Fixed<T extends Pair<List<@Nullable String>, List<@Nullable String>>>
                    extends Box<@Nullable String, @Nullable String, T> {}
                interface Cell<E extends @Nullable Object, F extends List<E>> {}
                interface Nested<X extends @Nullable Object, Y extends @Nullable Object,
                    T extends Pair<Cell<X, ?>, Cell<Y, ?>>> {}
                interface Cells<K extends @Nullable Object, T extends Pair<Cell<K, ?>, Cell<K, ?>>>
                    extends Nested<K, K, T> {}
                void cells(Cells<@Nullable String, ?> s) {
                  // BUG: Diagnostic matches: CELL
                  Nested<String, String, ?> t = s;
                }
                interface Direct<V, W extends V> {}
                void nested(Direct<Sub<@Nullable String, ?>, ?> s) {
                  // BUG: Diagnostic matches: NESTED
                  Direct<? extends Box<String, String, ?>, ?> t = s;
                }
                void shared(Sub<@Nullable String, ?> s) {
                  // BUG: Diagnostic matches: SHARED
                  Box<String, String, ?> t = s;
                  // BUG: Diagnostic matches: SHARED
                  Box<String, @Mark String, ?> marked = s;
                }
                void separate(Separate<@Nullable String, @Nullable String, ?> s) {
                  // BUG: Diagnostic matches: SEPARATE
                  Box<String, String, ?> t = s;
                }
                interface Annotated<K, T extends Pair<List<@Nullable K>, List<@Nullable K>>>
                    extends Box<@Nullable K, @Nullable K, T> {}
                void annotated(Annotated<String, ?> s) {
                  // BUG: Diagnostic matches: SEPARATE
                  Box<String, String, ?> t = s;
                }
                void fixed(Fixed<?> s) {
                  // BUG: Diagnostic matches: SEPARATE
                  Box<String, String, ?> t = s;
                }
                """))
        .doTest();
  }

  @Test
  public void projectedArgumentsKeepTheirVariablesInsideWrappers() {
    String element = " -> type argument for E of List";
    String x = "type argument for X of Box" + element;
    String y = "type argument for Y of Box" + element;
    String hidden = "type argument for T of Box -> upper bound of wildcard -> type argument for ";
    String a = hidden + "A of Pair" + element;
    String b = hidden + "B of Pair" + element;
    makeHelper()
        .expectErrorMessage("SHARED", paths(x, y, a))
        .expectErrorMessage("SEPARATE", paths(x, y, a, b))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B> {}
                interface Box<X, Y, T extends Pair<X, Y>> {}
                interface Sub<K extends @Nullable Object, T extends Pair<List<K>, List<K>>>
                    extends Box<List<K>, List<K>, T> {}
                interface Separate<K extends @Nullable Object, V extends @Nullable Object,
                    T extends Pair<List<K>, List<V>>> extends Box<List<K>, List<V>, T> {}
                interface Fixed<T extends Pair<List<@Nullable String>, List<@Nullable String>>>
                    extends Box<List<@Nullable String>, List<@Nullable String>, T> {}
                void shared(Sub<@Nullable String, ?> s) {
                  // BUG: Diagnostic matches: SHARED
                  Box<List<String>, List<String>, ?> t = s;
                }
                void independent(Separate<@Nullable String, @Nullable String, ?> s) {
                  // BUG: Diagnostic matches: SEPARATE
                  Box<List<String>, List<String>, ?> t = s;
                }
                void fixed(Fixed<?> s) {
                  // BUG: Diagnostic matches: SEPARATE
                  Box<List<String>, List<String>, ?> t = s;
                }
                """))
        .doTest();
  }

  @Test
  public void knownDefectCountsTheImplicitBoundOfAProjectedCellTwice() {
    String x = "type argument for X of Box -> ";
    String y = "type argument for Y of Box -> ";
    String e = "type argument for E of Cell";
    String f =
        "type argument for F of Cell -> upper bound of wildcard -> type argument for E of List";
    String hidden =
        "type argument for T of Box -> upper bound of wildcard -> type argument for A of Pair -> ";
    // Known defect: there are six positions. Both paths through T and Cell.F reach the same
    // List element supplied by K, but the diagnostic counts it twice.
    makeHelper()
        .expectErrorMessage(
            "CELLS", new NumberedPaths(7, List.of(x + e, x + f, y + e, y + f, hidden + e)))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B> {}
                interface Box<X, Y, T extends Pair<X, Y>> {}
                interface Cell<E extends @Nullable Object, F extends List<E>> {}
                interface Cells<K extends @Nullable Object, T extends Pair<Cell<K, ?>, Cell<K, ?>>>
                    extends Box<Cell<K, ?>, Cell<K, ?>, T> {}
                void shared(Cells<@Nullable String, ?> s) {
                  // BUG: Diagnostic matches: CELLS
                  Box<Cell<String, ?>, Cell<String, ?>, ?> t = s;
                }
                """))
        .doTest();
  }
}
