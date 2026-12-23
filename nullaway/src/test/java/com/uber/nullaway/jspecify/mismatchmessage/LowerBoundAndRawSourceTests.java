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

import java.util.Map;
import org.junit.Test;

/**
 * The outermost {@code ? super} bound gives the subtype requirement once per comparison. The
 * summary gives the relation at the differing node, which can be invariant or under another lower
 * bound. A raw type on either side has no type arguments to compare.
 */
public class LowerBoundAndRawSourceTests extends MismatchMessageTestBase {

  @Test
  public void lowerBoundExplainsTheInputEvenWhenTheClassHasNoMethods() {
    assertMessages(
        Map.of(
            "WILDCARD",
            """
            incompatible nullability in nested wildcard upper bound for T of Slot: source has Object where target requires a supertype of @Nullable Object
                source: Token<? super Slot<? extends Object>>
                                                     ^^^^^^
                target: Token<? super Slot<?>>
                                           ^ implicit upper bound: @Nullable Object (from T of Slot)
                reason: the target's ? super bound Slot<?> must be a subtype of Slot<? extends Object>.
            """,
            "CONCRETE",
            """
            incompatible nullability in nested wildcard upper bound for T of Slot: source has Object where target requires a supertype of @Nullable Object
                source: Token<Slot<? extends Object>>
                                             ^^^^^^
                target: Token<? super Slot<?>>
                                           ^ implicit upper bound: @Nullable Object (from T of Slot)
                reason: the target's ? super bound Slot<?> must be a subtype of Slot<? extends Object>.
            """),
        """
        static final class Token<T extends @Nullable Object> {}
        static final class Slot<T extends @Nullable Object> {}
        static void take(Token<? super Slot<?>> t) {}
        static void strict(Token<? super Slot<? extends Object>> t) {}
        void wildcard(Token<? super Slot<? extends Object>> t) {
          // BUG: Diagnostic matches: WILDCARD
          take(t);
        }
        void concrete(Token<Slot<? extends Object>> t) {
          // BUG: Diagnostic matches: CONCRETE
          take(t);
        }
        void reverse(Token<? super Slot<?>> t) {
          strict(t);
        }
        """);
  }

  @Test
  public void pathLocatesAnArgumentDeclaredOnlyInTheTargetsSupertype() {
    assertMessages(
        Map.of(
            "CLASS",
            """
            incompatible nullability in nested type argument for A of Base: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super Base<String>>
                                           ^^^^^^
                target: Token<? super Fixed>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for A of Base
                reason: the target's ? super bound Fixed must be a subtype of Base<String>.
                note: Fixed extends Base<@Nullable String>.
            """,
            "INTERFACE",
            """
            incompatible nullability in nested type argument for A of Shape: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super Shape<String>>
                                            ^^^^^^
                target: Token<? super Square>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for A of Shape
                reason: the target's ? super bound Square must be a subtype of Shape<String>.
                note: Square implements Shape<@Nullable String>.
            """),
        """
        static class Token<T extends @Nullable Object> {}
        static class Base<A extends @Nullable Object> {}
        static class Fixed extends Base<@Nullable String> {}
        interface Shape<A extends @Nullable Object> {}
        static class Square implements Shape<@Nullable String> {}
        void fixed(Token<? super Base<String>> source) {
          // BUG: Diagnostic matches: CLASS
          Token<? super Fixed> target = source;
        }
        void square(Token<? super Shape<String>> source) {
          // BUG: Diagnostic matches: INTERFACE
          Token<? super Square> target = source;
        }
        """);
  }

  @Test
  public void aLowerBoundDifferenceIsMarkedInBothTypes() {
    assertMessages(
        Map.of(
            "TOP_LEVEL",
            """
            incompatible nullability in wildcard lower bound for E of List: source has String where target requires a supertype of @Nullable String
                source: List<? super String>
                                     ^^^^^^
                target: List<? super @Nullable String>
                                     ^^^^^^^^^^^^^^^^
                reason: ? super @Nullable String requires a type argument that allows null, which String does not.
            """,
            "ALSO_INSIDE",
            """
            incompatible nullability in wildcard lower bound for E of List: source has List<String> where target requires a supertype of @Nullable List<@Nullable String>
                source: List<? super List<String>>
                                     ^^^^^^^^^^^^
                target: List<? super @Nullable List<@Nullable String>>
                                     ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
                reason: the target's ? super bound @Nullable List<@Nullable String> must be a subtype of List<String>.
            """,
            "ARRAY",
            """
            incompatible nullability in wildcard lower bound for E of List: source has String [] where target requires a supertype of String @Nullable []
                source: List<? super String []>
                                     ^^^^^^^^^
                target: List<? super String @Nullable []>
                                     ^^^^^^^^^^^^^^^^^^^
                reason: ? super String @Nullable [] requires a type argument that allows null, which String [] does not.
            """,
            "ARRAY_ALSO_INSIDE",
            """
            incompatible nullability in wildcard lower bound for E of List: source has String [] where target requires a supertype of @Nullable String @Nullable []
                source: List<? super String []>
                                     ^^^^^^^^^
                target: List<? super @Nullable String @Nullable []>
                                     ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
                reason: the target's ? super bound @Nullable String @Nullable [] must be a subtype of String [].
            """,
            "PARAMETERIZED",
            """
            incompatible nullability in wildcard lower bound for E of List: source has List<String> where target requires a supertype of @Nullable List<String>
                source: List<? super List<String>>
                                     ^^^^^^^^^^^^
                target: List<? super @Nullable List<String>>
                                     ^^^^^^^^^^^^^^^^^^^^^^
                reason: ? super @Nullable List<String> requires a type argument that allows null, which List<String> does not.
            """,
            "ENCLOSING_ALSO_INSIDE",
            """
            incompatible nullability in wildcard lower bound for E of List: source has Outer<String>.Inner where target requires a supertype of Outer<@Nullable String>.@Nullable Inner
                source: List<? super Outer<String>.Inner>
                                     ^^^^^^^^^^^^^^^^^^^
                target: List<? super Outer<@Nullable String>.@Nullable Inner>
                                     ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
                reason: the target's ? super bound Outer<@Nullable String>.@Nullable Inner must be a subtype of Outer<String>.Inner.
            """),
        """
        static class Outer<T extends @Nullable Object> {
          class Inner {}
        }
        void nonNullParameterizedLowerBound(List<? super List<String>> l) {
          // BUG: Diagnostic matches: PARAMETERIZED
          List<? super @Nullable List<String>> t = l;
        }
        void nonNullEnclosingLowerBound(List<? super Outer<String>.Inner> l) {
          // BUG: Diagnostic matches: ENCLOSING_ALSO_INSIDE
          List<? super Outer<@Nullable String>.@Nullable Inner> t = l;
        }
        static void takeNullableArrayLower(List<? super String @Nullable []> l) {}
        static void takeNullableElementsLower(List<? super @Nullable String @Nullable []> l) {}
        void nonNullArrayLowerBound(List<? super String []> l) {
          // BUG: Diagnostic matches: ARRAY
          takeNullableArrayLower(l);
        }
        void nonNullElementsLowerBound(List<? super String []> l) {
          // BUG: Diagnostic matches: ARRAY_ALSO_INSIDE
          takeNullableElementsLower(l);
        }
        static void takeNonNullLower(List<? super String> l) {}
        static void takeNullableLower(List<? super @Nullable String> l) {}
        static void takeNullableBoxLower(List<? super @Nullable List<@Nullable String>> l) {}
        void nullableSourceLowerBound(List<? super @Nullable String> l) {
          takeNonNullLower(l);
        }
        void nonNullSourceLowerBound(List<? super String> l) {
          // BUG: Diagnostic matches: TOP_LEVEL
          takeNullableLower(l);
        }
        void nonNullInsideLowerBound(List<? super List<String>> l) {
          // BUG: Diagnostic matches: ALSO_INSIDE
          takeNullableBoxLower(l);
        }
        """);
  }

  @Test
  public void aLowerBoundDifferenceIsMarkedAcrossASupertypeView() {
    assertMessage(
        """
        incompatible nullability in wildcard lower bound for T of Base: source has String where target requires a supertype of @Nullable String
            source: Sub<? super String>
                                ^^^^^^
            target: Base<? super @Nullable String>
                                 ^^^^^^^^^^^^^^^^
            reason: ? super @Nullable String requires a type argument that allows null, which String does not.
        """,
        """
        static class Base<T extends @Nullable Object> {}
        static class Sub<T extends @Nullable Object> extends Base<T> {}
        static void take(Base<? super @Nullable String> b) {}
        void test(Sub<? super String> s) {
          // BUG: Diagnostic matches: MESSAGE
          take(s);
        }
        """);
  }

  @Test
  public void eachNumberedLowerBoundDifferenceSaysTheTargetRequiresASupertype() {
    assertMessage(
        """
        incompatible nullability in wildcard lower bound for K of Map and 1 other differing position: source has String where target requires a supertype of @Nullable String
            source: Map<? super String, ? super String>
                                ^^^^^^          ^^^^^^
                                1               2
            target: Map<? super @Nullable String, ? super @Nullable String>
                                ^^^^^^^^^^^^^^^^          ^^^^^^^^^^^^^^^^
                                1                         2
         \s
            1. path: type argument for K of Map -> lower bound of wildcard
               source: String
               target: a supertype of @Nullable String
               reason: ? super @Nullable String requires a type argument that allows null, which String does not.
         \s
            2. path: type argument for V of Map -> lower bound of wildcard
               source: String
               target: a supertype of @Nullable String
               reason: ? super @Nullable String requires a type argument that allows null, which String does not.
        """,
        """
        static void takeLower(Map<? super @Nullable String, ? super @Nullable String> m) {}
        void numberedLower(Map<? super String, ? super String> m) {
          // BUG: Diagnostic matches: MESSAGE
          takeLower(m);
        }
        """);
  }

  @Test
  public void twoDifferencesInsideOneLowerBoundShareAnExplanation() {
    assertMessage(
        """
        incompatible nullability in nested type argument for A of Box and 1 other differing position: source has @Nullable String where target requires String
            source: List<? super Box<@Nullable String, @Nullable Integer>>
                                     ^^^^^^^^^^^^^^^^  ^^^^^^^^^^^^^^^^^
                                     1                 2
            target: List<? super Box<String, Integer>>
                                     ^^^^^^  ^^^^^^^
                                     1       2
         \s
            1. path: type argument for E of List -> lower bound of wildcard -> type argument for A of Box
               source: @Nullable String
               target: String
               reason: the target's ? super bound Box<String, Integer> must be a subtype of Box<@Nullable String, @Nullable Integer>.
         \s
            2. path: type argument for E of List -> lower bound of wildcard -> type argument for B of Box
               source: @Nullable Integer
               target: Integer
        """,
        """
        interface Box<A extends @Nullable Object, B extends @Nullable Object> {}
        void take(List<? super Box<String, Integer>> target) {}
        void test(List<? super Box<@Nullable String, @Nullable Integer>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void aRawTypeOnEitherSideIsAcceptedWithNoMismatchToReport() {
    makeHelper()
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                @SuppressWarnings("rawtypes")
                void rawSource(List raw) {
                  List<String> typed = raw;
                  typed.hashCode();
                }
                @SuppressWarnings("rawtypes")
                void nullableComponent(@Nullable List<String>[] source) {
                  List[] raw = source;
                  // BUG: Diagnostic contains: incompatible nullability in array component type
                  List<String>[] typed = source;
                }
                @SuppressWarnings("rawtypes")
                void nestedNullableComponent(@Nullable List<String>[][] source) {
                  List[][] raw = source;
                  // BUG: Diagnostic contains: incompatible nullability in nested array component type
                  List<String>[][] typed = source;
                }
                @SuppressWarnings("rawtypes")
                void rawArrayTarget(List<@Nullable String>[] typed) {
                  List[] raw = typed;
                  raw.hashCode();
                }
                """))
        .doTest();
  }

  @Test
  public void underALowerBoundTheTargetIsTheSubtypeSide() {
    assertMessages(
        Map.of(
            "REORDERING_SUBCLASS",
            """
            incompatible nullability in nested type argument for B of Pair: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: List<capture of ? super Pair<Integer, String>>
                                                              ^^^^^^
                target: List<? super Rev<@Nullable String, Integer>>
                                         ^^^^^^^^^^^^^^^^
                reason: the target's ? super bound Rev<@Nullable String, Integer> must be a subtype of Pair<Integer, String>.
            """,
            "WILDCARD_ONLY_IN_SOURCE",
            """
            incompatible nullability in nested type argument for T of Box: source has Object where target requires a supertype of @Nullable String
                source: List<capture of ? super Box<? extends Object>>
                                                              ^^^^^^
                target: List<? super Box<@Nullable String>>
                                         ^^^^^^^^^^^^^^^^
                reason: the target's ? super bound Box<@Nullable String> must be a subtype of Box<? extends Object>.
            """,
            "TWO_LOWER_BOUNDS",
            """
            incompatible nullability in nested wildcard lower bound for E of List: source has @Nullable String where target requires String
                source: List<? super List<? super @Nullable String>>
                                                  ^^^^^^^^^^^^^^^^
                target: List<? super List<? super String>>
                                                  ^^^^^^
                reason: the target's ? super bound List<? super String> must be a subtype of List<? super @Nullable String>.
            """,
            "TWO_LOWER_BOUNDS_THEN_A_TYPE_ARGUMENT",
            """
            incompatible nullability in nested type argument for T of Box: source has @Nullable String where target requires String
                source: List<? super List<? super Box<@Nullable String>>>
                                                      ^^^^^^^^^^^^^^^^
                target: List<? super List<? super Box<String>>>
                                                      ^^^^^^
                reason: the target's ? super bound List<? super Box<String>> must be a subtype of List<? super Box<@Nullable String>>.
            """),
        """
        static class Pair<A extends @Nullable Object, B extends @Nullable Object> {}
        static class Rev<X extends @Nullable Object, Y extends @Nullable Object> extends Pair<Y, X> {}
        static class Box<T extends @Nullable Object> {}
        static List<? super Pair<Integer, String>> pairs() { throw new RuntimeException(); }
        static List<? super Box<? extends Object>> boxes() { throw new RuntimeException(); }
        void reorderingSubclass() {
          // BUG: Diagnostic matches: REORDERING_SUBCLASS
          List<? super Rev<@Nullable String, Integer>> l = pairs();
          l.hashCode();
        }
        void wildcardOnlyInSource() {
          // BUG: Diagnostic matches: WILDCARD_ONLY_IN_SOURCE
          List<? super Box<@Nullable String>> l = boxes();
          l.hashCode();
        }
        static void takeTwo(List<? super List<? super String>> l) {}
        void twoLowerBounds(List<? super List<? super @Nullable String>> l) {
          // BUG: Diagnostic matches: TWO_LOWER_BOUNDS
          takeTwo(l);
        }
        static void takeTwoBoxes(List<? super List<? super Box<String>>> l) {}
        void twoLowerBoundsThenATypeArgument(List<? super List<? super Box<@Nullable String>>> l) {
          // BUG: Diagnostic matches: TWO_LOWER_BOUNDS_THEN_A_TYPE_ARGUMENT
          takeTwoBoxes(l);
        }
        """);
  }

  @Test
  public void aLowerBoundOfAnotherTypeWithTheSameErasureKeepsTheSubtypeReason() {
    assertMessage(
        """
        incompatible nullability in wildcard lower bound for T of Base: source has String where target requires a supertype of @Nullable T
            source: Base<? super String>
                                 ^^^^^^
            target: Base<? super @Nullable T>
                                 ^^^^^^^^^^^
            reason: the target's ? super bound @Nullable T must be a subtype of String.
        """,
        """
        static class Base<T extends @Nullable Object> {}
        <T extends String> void test(Base<? super String> s) {
          // BUG: Diagnostic matches: MESSAGE
          Base<? super @Nullable T> t = s;
        }
        """);
  }

  @Test
  public void theShortLowerBoundReasonHoldsForASourceWithoutTypeArguments() {
    assertMessage(
        """
        incompatible nullability in wildcard lower bound for T of Base: source has String where target requires a supertype of @Nullable String
            source:           Fixed
            source supertype: Base<String>
                                   ^^^^^^
            target:           Base<? super @Nullable String>
                                           ^^^^^^^^^^^^^^^^
            reason: ? super @Nullable String requires a type argument that allows null, which String does not.
        """,
        """
        static class Base<T extends @Nullable Object> {}
        static class Fixed extends Base<String> {}
        void test(Fixed s) {
          // BUG: Diagnostic matches: MESSAGE
          Base<? super @Nullable String> t = s;
        }
        """);
  }

  @Test
  public void
      aLowerBoundRelationStatesNothingFalseForTypeVariablesArraysIntersectionsOrANullableTarget() {
    assertMessages(
        Map.of(
            "TYPE_VARIABLE",
            """
            incompatible nullability in wildcard lower bound for E of List: source has T where target requires a supertype of @Nullable T
                source: List<T>
                             ^
                target: List<? super @Nullable T>
                                     ^^^^^^^^^^^
                reason: the target's ? super bound @Nullable T must be a subtype of T.
            """,
            "NULLABLE_TARGET",
            """
            incompatible nullability in nested type argument for A of Base: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super @Nullable Base<String>>
                                                     ^^^^^^
                target: Token<? super @Nullable Fixed>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for A of Base
                reason: the target's ? super bound @Nullable Fixed must be a subtype of @Nullable Base<String>.
            """,
            "INTERFACE_BOUND",
            """
            incompatible nullability in nested type argument for A of Shape: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super Shape<String>>
                                            ^^^^^^
                target: Token<? super T>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for A of Shape
                reason: the target's ? super bound T must be a subtype of Shape<String>.
                note: T extends Shape<@Nullable String>.
            """,
            "INTERFACE_EXTENDS",
            """
            incompatible nullability in nested type argument for A of Shape: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super Shape<String>>
                                            ^^^^^^
                target: Token<? super Tile>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for A of Shape
                reason: the target's ? super bound Tile must be a subtype of Shape<String>.
                note: Tile extends Shape<@Nullable String>.
            """,
            "ARRAY",
            """
            incompatible nullability in nested type argument for A of Base: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<? super Base<String> []>
                                           ^^^^^^
                target: Token<? super Fixed []>
                path: type argument for T of Token -> lower bound of wildcard -> component type -> type argument for A of Base
                reason: the target's ? super bound Fixed [] must be a subtype of Base<String> [].
            """,
            "INTERSECTION",
            """
            incompatible nullability in nested type argument for X of I: a non-wildcard type argument must have the same nullability in source and target; source has String where target requires @Nullable String
                source: Token<I<String> & J>
                target: Token<? super D>
                path: type argument for T of Token -> lower bound of wildcard -> type argument for X of I
                reason: the target's ? super bound D must be a subtype of I<String> & J.
            """),
        """
        static class Token<T extends @Nullable Object> {}
        static class Base<A extends @Nullable Object> {}
        static class Fixed extends Base<@Nullable String> {}
        interface Shape<A extends @Nullable Object> {}
        void array(Token<? super Base<String>[]> s) {
          // BUG: Diagnostic matches: ARRAY
          Token<? super Fixed[]> t = s;
        }
        interface I<X extends @Nullable Object> {}
        interface J {}
        static class P implements I<String>, J {}
        static class Q implements I<String>, J {}
        static class D implements I<@Nullable String>, J {}
        static <T extends @Nullable Object> Token<T> pick(T a, T b) {
          return new Token<>();
        }
        void intersection(P p, Q q) {
          var box = pick(p, q);
          // BUG: Diagnostic matches: INTERSECTION
          Token<? super D> t = box;
        }
        <T extends @Nullable Object> void typeVariable(List<T> s) {
          // BUG: Diagnostic matches: TYPE_VARIABLE
          List<? super @Nullable T> t = s;
        }
        void nullableTarget(Token<? super @Nullable Base<String>> s) {
          // BUG: Diagnostic matches: NULLABLE_TARGET
          Token<? super @Nullable Fixed> t = s;
        }
        interface Tile extends Shape<@Nullable String> {}
        void interfaceExtends(Token<? super Shape<String>> s) {
          // BUG: Diagnostic matches: INTERFACE_EXTENDS
          Token<? super Tile> t = s;
        }
        <T extends Shape<@Nullable String>> void interfaceBound(Token<? super Shape<String>> s) {
          // BUG: Diagnostic matches: INTERFACE_BOUND
          Token<? super T> t = s;
        }
        """);
  }
}
