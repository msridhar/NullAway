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
import com.uber.nullaway.generics.JSpecifyJavacConfig;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/**
 * A caret marks, in both printed types, the smallest node that differs in nullness, and no node the
 * target accepts as it is. Differences below one printed node, such as a {@code ?} whose implicit
 * bound holds two of them, share its caret, which is numbered for each.
 */
public class CaretTests extends MismatchMessageTestBase {

  @Test
  public void onlyTheInnermostDifferingNodeIsMarkedInsideAWildcardBound() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: List<? extends List<@Nullable String>>
                                        ^^^^^^^^^^^^^^^^
            target: List<? extends List<String>>
                                        ^^^^^^
        """,
        """
        static void take(List<? extends List<String>> l) {}
        void test(List<? extends List<@Nullable String>> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  @Test
  public void aClassInsideAnImplicitBoundViewedAsItsSupertypeIsMarkedAtTheWildcard() {
    assertMessages(
        Map.of(
            "WRITTEN",
            """
            incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                source: Box<?>
                            ^ implicit upper bound: ArrayList<@Nullable String> (from T of Box)
                target: Box<? extends List<String>>
                                           ^^^^^^
                path: type argument for T of Box -> upper bound of wildcard -> type argument for E of List
            """,
            "CAPTURED",
            """
            incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                source: Box<capture of ?>
                            ^^^^^^^^^^^^
                target: Box<? extends List<String>>
                                           ^^^^^^
                path: type argument for T of Box -> upper bound of wildcard -> type argument for E of List
                note: capture of ? is the captured type argument for T of Box, whose upper bound is ArrayList<@Nullable String>.
            """),
        """
        static class Box<T extends ArrayList<@Nullable String>> {}
        static void take(Box<? extends List<String>> b) {}
        static Box<?> make() {
          throw new RuntimeException();
        }
        void written(Box<?> b) {
          // BUG: Diagnostic matches: WRITTEN
          take(b);
        }
        void captured() {
          // BUG: Diagnostic matches: CAPTURED
          take(make());
        }
        """);
  }

  @Test
  public void caretSkipsATypeArgumentTheTargetAccepts() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for V of Map: source has @Nullable Object where target requires Object
            source: Map<? extends String, ? extends @Nullable Object>
                                                    ^^^^^^^^^^^^^^^^
            target: Map<? extends Object, ? extends Object>
                                                    ^^^^^^
        """,
        """
        static void take(Map<? extends Object, ? extends Object> m) {}
        void accepted(Map<? extends String, ? extends Object> m) {
          take(m);
        }
        void test(Map<? extends String, ? extends @Nullable Object> m) {
          // BUG: Diagnostic matches: MESSAGE
          take(m);
        }
        """);
  }

  @Test
  public void caretNamesTheConcreteArgumentWhenEveryWildcardIsAccepted() {
    assertMessage(
        """
        incompatible nullability in type argument for V of Map: source has @Nullable String where target requires String
            source: Map<? extends String, @Nullable String>
                                          ^^^^^^^^^^^^^^^^
            target: Map<? extends Object, String>
                                          ^^^^^^
        """,
        """
        static void take(Map<? extends Object, String> m) {}
        void accepted(Map<? extends String, String> m) {
          take(m);
        }
        void test(Map<? extends String, @Nullable String> m) {
          // BUG: Diagnostic matches: MESSAGE
          take(m);
        }
        """);
  }

  @Test
  public void caretMarksTheFailingArgumentWhereTheTargetRepeatsAType() {
    assertMessage(
        """
        incompatible nullability in type argument for C of Three: source has @Nullable String where target requires String
            source: Three<? extends String, String, @Nullable String>
                                                    ^^^^^^^^^^^^^^^^
            target: Three<? extends Object, String, String>
                                                    ^^^^^^
        """,
        """
        static class Three<A, B, C extends @Nullable Object> {}
        static void take(Three<? extends Object, String, String> t) {}
        void test(Three<? extends String, String, @Nullable String> t) {
          // BUG: Diagnostic matches: MESSAGE
          take(t);
        }
        """);
  }

  @Test
  public void onlyTheFailingArgumentIsNamedBesideAWildcardTheTargetAccepts() {
    assertMessage(
        """
        incompatible nullability in type argument for C of Three: source has @Nullable String where target requires String
            source: Three<?, String, @Nullable String>
                                     ^^^^^^^^^^^^^^^^
            target: Three<? extends @Nullable Object, String, String>
                                                              ^^^^^^
        """,
        """
        static class Three<A, B, C extends @Nullable Object> {}
        static void take(Three<? extends @Nullable Object, String, String> t) {}
        void test(Three<?, String, @Nullable String> t) {
          // BUG: Diagnostic matches: MESSAGE
          take(t);
        }
        """);
  }

  @Test
  public void bothPositionsAreMarkedWhereOneInstanceFillsTwoTypeArguments() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for K of Map and 1 other differing position: source has @Nullable Object where target requires Object
            source: Map<capture of ?, capture of ?>
                        ^^^^^^^^^^^^  ^^^^^^^^^^^^
                        1             2
            target: Map<? extends Object, ? extends Object>
                                  ^^^^^^            ^^^^^^
                                  1                 2
         \s
            1. path: type argument for K of Map -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: capture of ? is a captured wildcard whose upper bound is @Nullable Object.
         \s
            2. path: type argument for V of Map -> upper bound of wildcard
               source: @Nullable Object
               target: Object
               note: capture of ? is a captured wildcard whose upper bound is @Nullable Object.
        """,
        """
        static <T extends @Nullable Object> Map<T, T> duplicate(List<T> x) {
          throw new RuntimeException();
        }
        static void take(Map<? extends Object, ? extends Object> m) {}
        void test(List<?> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(duplicate(l));
        }
        """);
  }

  @Test
  public void aMismatchInsideAnArrayElementTypeArgumentIsMarked() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: List<@Nullable String> []
                         ^^^^^^^^^^^^^^^^
            target: List<String> []
                         ^^^^^^
        """,
        """
        static void take(List<String>[] l) {}
        void test(List<@Nullable String>[] l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  @Test
  public void aNullableArrayComponentTypeIsMarkedInsideATypeArgument() {
    assertMessage(
        """
        incompatible nullability in nested array component type: source has @Nullable String where target requires String
            source: List<@Nullable String []>
                         ^^^^^^^^^^^^^^^^
            target: List<String []>
                         ^^^^^^
        """,
        """
        static void take(List<String[]> l) {}
        void test(List<@Nullable String[]> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  @Test
  public void aNullableArrayTypeIsMarkedInsideATypeArgument() {
    assertMessage(
        """
        incompatible nullability in type argument for E of List: source has String @Nullable [] where target requires String []
            source: List<String @Nullable []>
                         ^^^^^^^^^^^^^^^^^^^
            target: List<String []>
                         ^^^^^^^^^
        """,
        """
        static void take(List<String[]> l) {}
        void test(List<String @Nullable []> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  @Test
  public void twoMismatchesUnderOneWildcardShareItsCaret() {
    assertMessage(
        """
        incompatible nullability in nested type argument for K of Map and 1 other differing position: source has @Nullable String where target requires String
            source: Foo<?>
                        ^
                        1,2
            target: Foo<? extends Map<String, String>>
                                      ^^^^^^  ^^^^^^
                                      1       2
         \s
            1. path: type argument for T of Foo -> upper bound of wildcard -> type argument for K of Map
               source: @Nullable String
               target: String
               note: the marked ? in the source has implicit upper bound Map<@Nullable String, @Nullable String> (from T of Foo).
         \s
            2. path: type argument for T of Foo -> upper bound of wildcard -> type argument for V of Map
               source: @Nullable String
               target: String
        """,
        """
        static class Foo<T extends Map<@Nullable String, @Nullable String>> {}
        static void take(Foo<? extends Map<String, String>> f) {}
        void test(Foo<?> f) {
          // BUG: Diagnostic matches: MESSAGE
          take(f);
        }
        """);
  }

  @Test
  public void twoMismatchesUnderOneNestedWildcardShareItsCaret() {
    assertMessage(
        """
        incompatible nullability in nested type argument for K of Map and 1 other differing position: source has @Nullable String where target requires String
            source: List<Foo<?>>
                             ^
                             1,2
            target: List<? extends Foo<? extends Map<String, String>>>
                                                     ^^^^^^  ^^^^^^
                                                     1       2
         \s
            1. path: type argument for E of List -> upper bound of wildcard -> type argument for T of Foo -> upper bound of wildcard -> type argument for K of Map
               source: @Nullable String
               target: String
               note: the marked ? in the source has implicit upper bound Map<@Nullable String, @Nullable String> (from T of Foo).
         \s
            2. path: type argument for E of List -> upper bound of wildcard -> type argument for T of Foo -> upper bound of wildcard -> type argument for V of Map
               source: @Nullable String
               target: String
        """,
        """
        static class Foo<T extends Map<@Nullable String, @Nullable String>> {}
        static void take(List<? extends Foo<? extends Map<String, String>>> f) {}
        void test(List<Foo<?>> f) {
          // BUG: Diagnostic matches: MESSAGE
          take(f);
        }
        """);
  }

  @Test
  public void classArgumentsKeepNullableButWildcardsOmitTheirOwnAnnotations() {
    CompilationTestHelper helper =
        makeTestHelperWithArgs(
            JSpecifyJavacConfig.withJSpecifyModeArgs(
                List.of(
                    "-XepOpt:NullAway:OnlyNullMarked=true",
                    "-XepOpt:NullAway:CustomNullableAnnotations=Test.CanBeNull,p.Nullable")));
    String withoutAnnotation =
        """
        incompatible nullability in wildcard upper bound for K of Map: source has @Nullable Object where target requires Object
            source: Map<?, String>
                        ^ implicit upper bound: @Nullable Object (from K of Map)
            target: Map<? extends Object, String>
                                  ^^^^^^
        """;
    Map.of(
            "NULLABLE_WITH_A_VALUE",
            """
            incompatible nullability in wildcard upper bound for K of Map: source has @Nullable Object where target requires Object
                source: Map<?, @Nullable String>
                            ^ implicit upper bound: @Nullable Object (from K of Map)
                target: Map<? extends Object, @Nullable String>
                                      ^^^^^^
            """,
            "ANNOTATED_WILDCARD",
            withoutAnnotation,
            "NULLABLE_WILDCARD",
            withoutAnnotation,
            "TAINTED",
            withoutAnnotation,
            "TAINTED_ARRAY_ELEMENT",
            """
            incompatible nullability in wildcard upper bound for K of Map: source has @Nullable Object where target requires Object
                source: Map<?, String []>
                            ^ implicit upper bound: @Nullable Object (from K of Map)
                target: Map<? extends Object, String []>
                                      ^^^^^^
            """,
            "CUSTOM_NULLABLE",
            withoutAnnotation)
        .forEach((key, expected) -> helper.expectErrorMessage(key, messageIs(expected)));
    helper
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE)
                @interface Tainted {}
                @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE)
                @interface CanBeNull {}
                static void takeCustom(Map<? extends Object, @CanBeNull String> m) {}
                void customNullable(Map<?, @CanBeNull String> custom) {
                  // BUG: Diagnostic matches: CUSTOM_NULLABLE
                  takeCustom(custom);
                }
                static void take(Map<? extends Object, String> m) {}
                static void takeArrays(Map<? extends Object, @Tainted String[]> m) {}
                void tainted(Map<?, @Tainted String> tainted) {
                  // BUG: Diagnostic matches: TAINTED
                  take(tainted);
                }
                void taintedArrayElement(Map<?, @Tainted String[]> m) {
                  // BUG: Diagnostic matches: TAINTED_ARRAY_ELEMENT
                  takeArrays(m);
                }
                static void takeNullableValues(Map<? extends Object, @Nullable String> m) {}
                void nullableWithAValue(Map<?, @p.Nullable("x") String> m) {
                  // BUG: Diagnostic matches: NULLABLE_WITH_A_VALUE
                  takeNullableValues(m);
                }
                void annotatedWildcard(Map<@Tainted ?, String> m) {
                  // BUG: Diagnostic matches: ANNOTATED_WILDCARD
                  take(m);
                }
                // BUG: Diagnostic contains: nullness annotations cannot be written directly on a wildcard
                void nullableWildcard(Map<@Nullable ?, String> m) {
                  // BUG: Diagnostic matches: NULLABLE_WILDCARD
                  take(m);
                }
                """))
        .addSourceLines(
            "p/Nullable.java",
            """
            package p;
            @java.lang.annotation.Target(java.lang.annotation.ElementType.TYPE_USE)
            public @interface Nullable {
              String value();
            }
            """)
        .doTest();
  }

  @Test
  public void aNumberThatWouldRunIntoTheOneBeforeItGoesOnAnotherRow() {
    assertMessages(
        Map.of(
            "COLLIDING",
            """
            incompatible nullability in nested type argument for A of Three and 4 other differing positions: source has @Nullable String where target requires String
                source: ThreeAndTwo<?, ?>
                                    ^  ^
                                    1,2,3
                                       4,5
                target: ThreeAndTwo<? extends Three<String, String, String>, ? extends Two<String, String>>
                                                    ^^^^^^  ^^^^^^  ^^^^^^                 ^^^^^^  ^^^^^^
                                                    1       2       3                      4       5
             \s
                1. path: type argument for A of ThreeAndTwo -> upper bound of wildcard -> type argument for A of Three
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Three<@Nullable String, @Nullable String, @Nullable String> (from A of ThreeAndTwo).
             \s
                2. path: type argument for A of ThreeAndTwo -> upper bound of wildcard -> type argument for B of Three
                   source: @Nullable String
                   target: String
             \s
                3. path: type argument for A of ThreeAndTwo -> upper bound of wildcard -> type argument for C of Three
                   source: @Nullable String
                   target: String
             \s
                4. path: type argument for B of ThreeAndTwo -> upper bound of wildcard -> type argument for A of Two
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Two<@Nullable String, @Nullable String> (from B of ThreeAndTwo).
             \s
                5. path: type argument for B of ThreeAndTwo -> upper bound of wildcard -> type argument for B of Two
                   source: @Nullable String
                   target: String
            """,
            "COLLIDING_INSIDE_A_MARKED_NODE",
            """
            incompatible nullability in wildcard upper bound for A of Pair and 4 other differing positions: source has @Nullable TwoAndTwo<?, ?> where target requires TwoAndTwo<?, ?>
                source: Same<@Nullable TwoAndTwo<?, ?>>
                             ^^^^^^^^^^^^^^^^^^^^^^^^^
                             1
                                                 ^  ^
                                                 2,3
                                                    4,5
                target: Pair<? extends TwoAndTwo<?, ?>, ? extends @Nullable TwoAndTwo<? extends Two<String, String>, ? extends Two<String, String>>>
                                       ^^^^^^^^^^^^^^^                                              ^^^^^^  ^^^^^^                 ^^^^^^  ^^^^^^
                                       1                                                            2       3                      4       5
             \s
                1. path: type argument for A of Pair -> upper bound of wildcard
                   source: @Nullable TwoAndTwo<?, ?>
                   target: TwoAndTwo<?, ?>
             \s
                2. path: type argument for B of Pair -> upper bound of wildcard -> type argument for A of TwoAndTwo -> upper bound of wildcard -> type argument for A of Two
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Two<@Nullable String, @Nullable String> (from A of TwoAndTwo).
             \s
                3. path: type argument for B of Pair -> upper bound of wildcard -> type argument for A of TwoAndTwo -> upper bound of wildcard -> type argument for B of Two
                   source: @Nullable String
                   target: String
             \s
                4. path: type argument for B of Pair -> upper bound of wildcard -> type argument for B of TwoAndTwo -> upper bound of wildcard -> type argument for A of Two
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Two<@Nullable String, @Nullable String> (from B of TwoAndTwo).
             \s
                5. path: type argument for B of Pair -> upper bound of wildcard -> type argument for B of TwoAndTwo -> upper bound of wildcard -> type argument for B of Two
                   source: @Nullable String
                   target: String
            """,
            "COLLIDING_ABOVE_A_DEEPER_CARET",
            """
            incompatible nullability in nested type argument for A of Three and 4 other differing positions: source has @Nullable String where target requires String
                source: ThreeThenSame<?, @Nullable List<@Nullable String>>
                                      ^  ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
                                      1,2,3
                                         4
                                                        ^^^^^^^^^^^^^^^^
                                                        5
                target: Triple<? extends Three<String, String, String>, ? extends List<@Nullable String>, ? extends @Nullable List<String>>
                                               ^^^^^^  ^^^^^^  ^^^^^^             ^^^^^^^^^^^^^^^^^^^^^^                           ^^^^^^
                                               1       2       3                  4                                                5
             \s
                1. path: type argument for A of Triple -> upper bound of wildcard -> type argument for A of Three
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Three<@Nullable String, @Nullable String, @Nullable String> (from X of ThreeThenSame).
             \s
                2. path: type argument for A of Triple -> upper bound of wildcard -> type argument for B of Three
                   source: @Nullable String
                   target: String
             \s
                3. path: type argument for A of Triple -> upper bound of wildcard -> type argument for C of Three
                   source: @Nullable String
                   target: String
             \s
                4. path: type argument for B of Triple -> upper bound of wildcard
                   source: @Nullable List<@Nullable String>
                   target: List<@Nullable String>
             \s
                5. path: type argument for C of Triple -> upper bound of wildcard -> type argument for E of List
                   source: @Nullable String
                   target: String
            """,
            "FITTING",
            """
            incompatible nullability in nested type argument for A of Two and 2 other differing positions: source has @Nullable String where target requires String
                source: OneAndTwo<?, ?>
                                  ^  ^
                                  1  2,3
                target: OneAndTwo<? extends Two<String, String>, ? extends Two<String, String>>
                                                ^^^^^^                         ^^^^^^  ^^^^^^
                                                1                              2       3
             \s
                1. path: type argument for A of OneAndTwo -> upper bound of wildcard -> type argument for A of Two
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Two<@Nullable String, String> (from A of OneAndTwo).
             \s
                2. path: type argument for B of OneAndTwo -> upper bound of wildcard -> type argument for A of Two
                   source: @Nullable String
                   target: String
                   note: the marked ? in the source has implicit upper bound Two<@Nullable String, @Nullable String> (from B of OneAndTwo).
             \s
                3. path: type argument for B of OneAndTwo -> upper bound of wildcard -> type argument for B of Two
                   source: @Nullable String
                   target: String
            """),
        """
        static class Two<A extends @Nullable Object, B extends @Nullable Object> {}
        static class Three<A extends @Nullable Object, B extends @Nullable Object, C extends @Nullable Object> {}
        static class ThreeAndTwo<A extends Three<@Nullable String, @Nullable String, @Nullable String>, B extends Two<@Nullable String, @Nullable String>> {}
        static class TwoAndTwo<A extends Two<@Nullable String, @Nullable String>, B extends Two<@Nullable String, @Nullable String>> {}
        static class OneAndTwo<A extends Two<@Nullable String, String>, B extends Two<@Nullable String, @Nullable String>> {}
        interface Pair<A extends @Nullable Object, B extends @Nullable Object> {}
        interface Same<T extends @Nullable Object> extends Pair<T, T> {}
        static void takeThreeAndTwo(ThreeAndTwo<? extends Three<String, String, String>, ? extends Two<String, String>> t) {}
        static void takePair(Pair<? extends TwoAndTwo<?, ?>, ? extends @Nullable TwoAndTwo<? extends Two<String, String>, ? extends Two<String, String>>> p) {}
        static void takeOneAndTwo(OneAndTwo<? extends Two<String, String>, ? extends Two<String, String>> o) {}
        void colliding(ThreeAndTwo<?, ?> t) {
          // BUG: Diagnostic matches: COLLIDING
          takeThreeAndTwo(t);
        }
        void collidingInsideAMarkedNode(Same<@Nullable TwoAndTwo<?, ?>> s) {
          // BUG: Diagnostic matches: COLLIDING_INSIDE_A_MARKED_NODE
          takePair(s);
        }
        interface Triple<A extends Three<@Nullable String, @Nullable String, @Nullable String>, B extends @Nullable Object, C extends @Nullable Object> {}
        interface ThreeThenSame<X extends Three<@Nullable String, @Nullable String, @Nullable String>, T extends @Nullable Object> extends Triple<X, T, T> {}
        static void takeTriple(Triple<? extends Three<String, String, String>, ? extends List<@Nullable String>, ? extends @Nullable List<String>> t) {}
        void collidingAboveADeeperCaret(ThreeThenSame<?, @Nullable List<@Nullable String>> t) {
          // BUG: Diagnostic matches: COLLIDING_ABOVE_A_DEEPER_CARET
          takeTriple(t);
        }
        void fitting(OneAndTwo<?, ?> o) {
          // BUG: Diagnostic matches: FITTING
          takeOneAndTwo(o);
        }
        """);
  }

  @Test
  public void anIntersectionIsMarkedOnceAsOneNode() {
    assertMessages(
        Map.of(
            "INTERSECTION",
            """
            incompatible nullability in wildcard lower bound for E of List: source has I1 & I2<String> where target requires a supertype of @Nullable C1
                source: List<I1 & I2<String>>
                             ^^^^^^^^^^^^^^^
                target: List<? super @Nullable C1>
                                     ^^^^^^^^^^^^
                reason: the target's ? super bound @Nullable C1 must be a subtype of I1 & I2<String>.
            """,
            "INTERSECTION_BELOW_ANOTHER_TYPE_ARGUMENT",
            """
            incompatible nullability in wildcard lower bound for V of Map: source has I1 & I2<String> where target requires a supertype of @Nullable C1
                source: Map<String, I1 & I2<String>>
                                    ^^^^^^^^^^^^^^^
                target: Map<String, ? super @Nullable C1>
                                            ^^^^^^^^^^^^
                reason: the target's ? super bound @Nullable C1 must be a subtype of I1 & I2<String>.
            """),
        """
        interface I1 {}
        interface I2<T> {}
        static class C1 implements I1, I2<String> {}
        static class C2 implements I1, I2<String> {}
        static <T> List<T> of2(T a, T b) {
          throw new RuntimeException();
        }
        void intersection(C1 a, C2 b) {
          var l = of2(a, b);
          // BUG: Diagnostic matches: INTERSECTION
          List<? super @Nullable C1> t = l;
        }
        static <T> Map<String, T> mapOf2(T a, T b) {
          throw new RuntimeException();
        }
        void intersectionBelowAnotherTypeArgument(C1 a, C2 b) {
          var m = mapOf2(a, b);
          // BUG: Diagnostic matches: INTERSECTION_BELOW_ANOTHER_TYPE_ARGUMENT
          Map<String, ? super @Nullable C1> t = m;
        }
        """);
  }

  @Test
  public void aProjectedVariableKeepsItsQualifierInTheSummaryAndBound() {
    makeHelper()
        .expectErrorMessage(
            "BOUND",
            message ->
                message.contains("source has @NonNull X where target requires @Nullable X")
                    && message.contains(
                        "implicit upper bound: List<@NonNull X> (from T of Holder)"))
        .expectErrorMessage(
            "MAP",
            message ->
                message.contains("source has @NonNull X where target requires @Nullable X")
                    && message.contains("source: Map<@NonNull X, X>\n                ^^^^^^^^^^"))
        .expectErrorMessage(
            "ARRAY",
            message -> message.contains("source: List<@NonNull X []>\n                 ^^^^^^^^^^"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                static class Outer<X extends @Nullable Object> {
                  class Holder<T extends List<@NonNull X>> {}
                  void take(Holder<? extends List<@Nullable X>> target) {}
                  void bound(Holder<?> source) {
                    // BUG: Diagnostic matches: BOUND
                    take(source);
                  }
                  void direct(Map<@NonNull X, X> source) {
                    // BUG: Diagnostic matches: MAP
                    Map<@Nullable X, X> target = source;
                  }
                  void array(List<@NonNull X[]> source) {
                    // BUG: Diagnostic matches: ARRAY
                    List<@Nullable X[]> target = source;
                  }
                }
                """))
        .doTest();
  }

  @Test
  public void anonymousTypesNameTheirSuperclassOrInterface() {
    makeHelper()
        .expectErrorMessage(
            "OBJECT",
            message ->
                message.contains(
                        "source has @Nullable <anonymous Object> where target requires Object")
                    && message.contains(
                        "source: Box<@Nullable <anonymous Object>>\n                ^^^^^^^^^^^^^^^^^^^^^^^^^^^^"))
        .expectErrorMessage(
            "INTERFACE",
            message ->
                message.contains(
                        "source has @Nullable <anonymous Runnable> where target requires Runnable")
                    && message.contains("source: Box<@Nullable <anonymous Runnable>>"))
        .expectErrorMessage(
            "NEIGHBOR",
            message ->
                message.contains(
                    "source: Pair<<anonymous Runnable>, @Nullable String>\n                                       ^^^^^^^^^^^^^^^^"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Box<T extends @Nullable Object> {}
                interface Pair<T, R extends @Nullable Object> {}
                <T> Box<@Nullable T> box(T x) { throw new Error(); }
                <T> Pair<T, @Nullable String> pair(T x) { throw new Error(); }
                void superclass() {
                  var a = box(new Object() {});
                  // BUG: Diagnostic matches: OBJECT
                  Box<? extends Object> target = a;
                }
                void implemented() {
                  var a = box(new Runnable() { public void run() {} });
                  // BUG: Diagnostic matches: INTERFACE
                  Box<? extends Runnable> target = a;
                }
                void adjacent() {
                  var a = pair(new Runnable() { public void run() {} });
                  // BUG: Diagnostic matches: NEIGHBOR
                  Pair<?, String> target = a;
                }
                """))
        .doTest();
  }

  @Test
  public void aCaretCountsASupplementaryLetterAsOneColumn() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of 𝐁𝐨𝐱: source has @Nullable Object where target requires Object
            source: 𝐁𝐨𝐱<?>
                        ^ implicit upper bound: @Nullable Object (from T of 𝐁𝐨𝐱)
            target: 𝐁𝐨𝐱<? extends Object>
                                  ^^^^^^
        """,
        """
        static class 𝐁𝐨𝐱<T extends @Nullable Object> {}
        void test(𝐁𝐨𝐱<?> source) {
          // BUG: Diagnostic matches: MESSAGE
          𝐁𝐨𝐱<? extends Object> target = source;
        }
        """);
  }
}
