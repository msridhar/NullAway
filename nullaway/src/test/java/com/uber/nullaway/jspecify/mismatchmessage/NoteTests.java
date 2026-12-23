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
 * A marked wildcard can show a printable implicit bound. A source explanation says where the source
 * takes a nullness its printed form does not show: the upper bound an unbounded or lower-bounded
 * wildcard takes from its type parameter, or the upper bound of a captured wildcard. A single bare
 * wildcard can show its bound at the caret. Longer notes elide other type arguments that contain
 * {@code ?} or {@code <}. A source that prints its own nullness gets no note.
 */
public class NoteTests extends MismatchMessageTestBase {

  @Test
  public void aCaptureInAnArrayHasNoTypeParameterAtItsCaret() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: capture of ? []
                    ^^^^^^^^^^^^
            target: List<String> []
                         ^^^^^^
            path: component type -> type argument for E of List
            note: capture of ? is a captured wildcard whose upper bound is List<@Nullable String>.
        """,
        """
        interface Box<T extends List<@Nullable String>> {
          T[] get();
        }
        void take(List<String>[] target) {}
        void test(Box<?> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source.get());
        }
        """);
  }

  @Test
  public void aTargetCaretShowsOnlyTheBoundOfThePrintedWildcardInsideALowerBound() {
    assertMessages(
        Map.of(
            "DIFFERENT_BOUND",
            """
            incompatible nullability in nested wildcard upper bound for T of Base: source has Object where target requires a supertype of @Nullable Object
                source: List<? super Base<? extends Object>>
                                                    ^^^^^^
                target: List<? super Sub<?>>
                                         ^
                path: type argument for E of List -> lower bound of wildcard -> type argument for T of Base -> upper bound of wildcard
                note: for the marked ? in the target, NullAway uses the upper bound @Nullable Object.
                reason: the target's ? super bound Sub<?> must be a subtype of Base<? extends Object>.
            """,
            "SAME_BOUND",
            """
            incompatible nullability in nested wildcard upper bound for T of Base: source has Object where target requires a supertype of @Nullable Object
                source: List<? super Base<? extends Object>>
                                                    ^^^^^^
                target: List<? super Same<?>>
                                          ^ implicit upper bound: @Nullable Object (from U of Same)
                reason: the target's ? super bound Same<?> must be a subtype of Base<? extends Object>.
            """),
        """
        static class Base<T extends @Nullable Object> {}
        static class Sub<U extends String> extends Base<U> {}
        static class Same<U extends @Nullable Object> extends Base<U> {}
        void takeSub(List<? super Sub<?>> target) {}
        void takeSame(List<? super Same<?>> target) {}
        void differentBound(List<? super Base<? extends Object>> source) {
          // BUG: Diagnostic matches: DIFFERENT_BOUND
          takeSub(source);
        }
        void sameBound(List<? super Base<? extends Object>> source) {
          // BUG: Diagnostic matches: SAME_BOUND
          takeSame(source);
        }
        """);
  }

  @Test
  public void theTargetCaretSubstitutesTheFirstArgumentIntoTheSecondBound() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for B of Dep: source has String where target requires a supertype of @Nullable String
            source: List<? super Dep<@Nullable String, ? extends String>>
                                                                 ^^^^^^
            target: List<? super Dep<@Nullable String, ?>>
                                                       ^ implicit upper bound: @Nullable String (from B of Dep)
            reason: the target's ? super bound Dep<@Nullable String, ?> must be a subtype of Dep<@Nullable String, ? extends String>.
        """,
        """
        static class Dep<A extends @Nullable Object, B extends A> {}
        void test(List<? super Dep<@Nullable String, ? extends String>> source) {
          // BUG: Diagnostic matches: MESSAGE
          List<? super Dep<@Nullable String, ?>> target = source;
        }
        """);
  }

  @Test
  public void eachMarkedTargetWildcardGetsItsOwnBound() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List and 2 other differing positions: source has @Nullable String where target requires String
            source: Trio<List<@Nullable String>, List<@Nullable Integer>, List<@Nullable String>>
                              ^^^^^^^^^^^^^^^^        ^^^^^^^^^^^^^^^^^        ^^^^^^^^^^^^^^^^
                              1                       2                        3
            target: Trio<?, ?, ?>
                         ^  ^  ^
                         1  2  3
         \s
            1. path: type argument for A of Trio -> upper bound of wildcard -> type argument for E of List
               source: @Nullable String
               target: String
               note: the marked ? in the target has implicit upper bound List<String> (from A of Trio).
         \s
            2. path: type argument for B of Trio -> upper bound of wildcard -> type argument for E of List
               source: @Nullable Integer
               target: Integer
               note: the marked ? in the target has implicit upper bound List<Integer> (from B of Trio).
         \s
            3. path: type argument for C of Trio -> upper bound of wildcard -> type argument for E of List
               source: @Nullable String
               target: String
               note: the marked ? in the target has implicit upper bound List<String> (from C of Trio).
        """,
        """
        interface Trio<A extends List<String>, B extends List<Integer>, C extends List<String>> {}
        void take(Trio<?, ?, ?> target) {}
        void test(Trio<List<@Nullable String>, List<@Nullable Integer>, List<@Nullable String>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void targetWildcardWithAnExplicitLowerBoundExplainsItsImplicitUpperBound() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of List: source has Object where target requires a supertype of @Nullable Object
            source: List<? super List<? extends Object>>
                                                ^^^^^^
            target: List<? super List<? super String>>
                                      ^^^^^^^^^^^^^^
            path: type argument for E of List -> lower bound of wildcard -> type argument for E of List -> upper bound of wildcard
            note: the marked ? super String in the target has implicit upper bound @Nullable Object (from E of List).
            reason: the target's ? super bound List<? super String> must be a subtype of List<? extends Object>.
        """,
        """
        void take(List<? super List<? super String>> target) {}
        void test(List<? super List<? extends Object>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void targetBoundUsesTheFormalForACaptureCreatedByTheComparison() {
    assertMessage(
        """
        incompatible nullability in nested type argument for B of Pair: source has @Nullable String where target requires String
            source: Box<Integer, Pair<Integer, @Nullable String>>
                                               ^^^^^^^^^^^^^^^^
            target: Box<?, ?>
                           ^ implicit upper bound: Pair<X, String> (from T of Box)
            path: type argument for T of Box -> upper bound of wildcard -> type argument for B of Pair
            note: X is the first type argument of Box.
        """,
        """
        interface Pair<A, B extends @Nullable Object> {}
        interface Box<X, T extends Pair<X, String>> {}
        void take(Box<?, ?> target) {}
        void test(Box<Integer, Pair<Integer, @Nullable String>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void aTargetBoundExplainsEachFormalItPrintsOnce() {
    assertMessages(
        Map.of(
            "TWO",
            """
            incompatible nullability in nested type argument for C of Trio: source has @Nullable String where target requires String
                source: Two<Integer, Long, Trio<Integer, Long, @Nullable String>>
                                                               ^^^^^^^^^^^^^^^^
                target: Two<?, ?, ?>
                                  ^ implicit upper bound: Trio<X, Y, String> (from T of Two)
                path: type argument for T of Two -> upper bound of wildcard -> type argument for C of Trio
                note: X is the first type argument of Two.
                note: Y is the second type argument of Two.
            """,
            "REPEATED",
            """
            incompatible nullability in nested type argument for C of Trio: source has @Nullable String where target requires String
                source: Same<Integer, Trio<Integer, Integer, @Nullable String>>
                                                             ^^^^^^^^^^^^^^^^
                target: Same<?, ?>
                                ^ implicit upper bound: Trio<X, X, String> (from T of Same)
                path: type argument for T of Same -> upper bound of wildcard -> type argument for C of Trio
                note: X is the first type argument of Same.
            """),
        """
        interface Trio<A, B, C extends @Nullable Object> {}
        interface Two<X, Y, T extends Trio<X, Y, String>> {}
        interface Same<X, T extends Trio<X, X, String>> {}
        void takeTwo(Two<?, ?, ?> target) {}
        void takeSame(Same<?, ?> target) {}
        void two(Two<Integer, Long, Trio<Integer, Long, @Nullable String>> source) {
          // BUG: Diagnostic matches: TWO
          takeTwo(source);
        }
        void same(Same<Integer, Trio<Integer, Integer, @Nullable String>> source) {
          // BUG: Diagnostic matches: REPEATED
          takeSame(source);
        }
        """);
  }

  @Test
  public void distinctBoundsWithTheSameSimpleNameDoNotShareProvenance() {
    makeHelper()
        .addSourceLines("a/Bound.java", "package a; public class Bound {}")
        .addSourceLines("b/Bound.java", "package b; public class Bound extends a.Bound {}")
        .expectErrorMessage(
            "PACKAGE_SUBCLASS",
            messageIs(
                """
                incompatible nullability in wildcard upper bound for T of Base: source has @Nullable Bound where target requires Bound
                    source: Sub<?>
                                ^
                    target: Base<? extends Bound>
                                           ^^^^^
                """))
        .expectErrorMessage(
            "PACKAGE_GRANDCHILD",
            messageIs(
                """
                incompatible nullability in wildcard upper bound for T of Base: source has @Nullable Bound where target requires Bound
                    source: Child<?>
                                  ^
                    target: Base<? extends Bound>
                                           ^^^^^
                """))
        .expectErrorMessage(
            "EQUIVALENT_BOUND",
            messageIs(
                """
                incompatible nullability in wildcard upper bound for T of Base: source has @Nullable Bound where target requires Bound
                    source: Same<?>
                                 ^ implicit upper bound: @Nullable Bound (from U of Same)
                    target: Base<? extends Bound>
                                           ^^^^^
                """))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                static class Base<T extends a.@Nullable Bound> {}
                static class Sub<U extends b.@Nullable Bound> extends Base<U> {}
                static class Child<V extends b.@Nullable Bound> extends Sub<V> {}
                static class Same<U extends a.@Nullable Bound> extends Base<U> {}
                static void take(Base<? extends a.Bound> value) {}
                void direct(Sub<?> value) {
                  // BUG: Diagnostic matches: PACKAGE_SUBCLASS
                  take(value);
                }
                void transitive(Child<?> value) {
                  // BUG: Diagnostic matches: PACKAGE_GRANDCHILD
                  take(value);
                }
                void equivalent(Same<?> value) {
                  // BUG: Diagnostic matches: EQUIVALENT_BOUND
                  take(value);
                }
                """))
        .doTest();
  }

  @Test
  public void sameNamedBoundFromANestedSubclassDoesNotSupplyTheNote() {
    assertMessages(
        Map.of(
            "NESTED_SUBCLASS",
            """
            incompatible nullability in wildcard upper bound for T of Base: source has @Nullable Limit where target requires Limit
                source: Sub<?>
                            ^
                target: Base<? extends Limit>
                                       ^^^^^
            """,
            "NESTED_GRANDCHILD",
            """
            incompatible nullability in wildcard upper bound for T of Base: source has @Nullable Limit where target requires Limit
                source: Child<?>
                              ^
                target: Base<? extends Limit>
                                       ^^^^^
            """),
        """
        static class One { static class Limit {} }
        static class Two { static class Limit extends One.Limit {} }
        static class Base<T extends One.@Nullable Limit> {}
        static class Sub<U extends Two.@Nullable Limit> extends Base<U> {}
        static class Child<V extends Two.@Nullable Limit> extends Sub<V> {}
        static void take(Base<? extends One.Limit> value) {}
        void direct(Sub<?> value) {
          // BUG: Diagnostic matches: NESTED_SUBCLASS
          take(value);
        }
        void transitive(Child<?> value) {
          // BUG: Diagnostic matches: NESTED_GRANDCHILD
          take(value);
        }
        """);
  }

  @Test
  public void omitsNoteWhenTheComparedSupertypeLeavesAnEnclosingParameterUnsubstituted() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of Base: source has @Nullable List<O> where target requires List<String>
            source: Sub<?>
                        ^
            target: Outer<String>.Base<? extends List<String>>
                                                 ^^^^^^^^^^^^
        """,
        """
        static class Outer<O> { class Base<T extends @Nullable List<O>> {} }
        static class Sub<U extends @Nullable List<String>> extends Outer<String>.Base<U> {
          Sub(Outer<String> outer) { outer.super(); }
        }
        static void take(Outer<String>.Base<? extends List<String>> value) {}
        void equivalent(Sub<?> value) {
          // BUG: Diagnostic matches: MESSAGE
          take(value);
        }
        """);
  }

  @Test
  public void equivalentIntersectionBoundsKeepTheirOriginRegardlessOfInterfaceOrder() {
    assertMessages(
        Map.of(
            "REORDERED_INTERFACES",
            """
            incompatible nullability in nested array component type: source has @Nullable String where target requires String
                source: Same<?>
                             ^ implicit upper bound: Pair<? extends @Nullable String [], ?> & Second & First (from U of Same)
                target: Base<? extends Pair<? extends String [], ?>>
                                                      ^^^^^^
                path: type argument for T of Base -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> component type
            """,
            "NARROWER_ARRAY_COMPONENT",
            """
            incompatible nullability in nested array component type: source has @Nullable String where target requires String
                source: Narrow<?>
                               ^
                target: Base<? extends Pair<? extends String [], ?>>
                                                      ^^^^^^
                path: type argument for T of Base -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> component type
            """,
            "ADDITIONAL_INTERSECTION_COMPONENT",
            """
            incompatible nullability in nested array component type: source has @Nullable String where target requires String
                source: Additional<?>
                                   ^
                target: Base<? extends Pair<? extends String [], ?>>
                                                      ^^^^^^
                path: type argument for T of Base -> upper bound of wildcard -> type argument for A of Pair -> upper bound of wildcard -> component type
            """),
        """
        interface Pair<A extends @Nullable Object, B extends @Nullable Object> {}
        interface First {}
        interface Second {}
        interface Extra {}
        static class Base<T extends Pair<? extends @Nullable String[], ?> & First & Second> {}
        static class Same<U extends Pair<? extends @Nullable String[], ?> & Second & First> extends Base<U> {}
        static class Narrow<U extends Pair<? extends String[], ?> & First & Second> extends Base<U> {}
        static class Additional<U extends Pair<? extends @Nullable String[], ?> & First & Second & Extra>
            extends Base<U> {}
        static void take(Base<? extends Pair<? extends String[], ?>> value) {}
        void equivalent(Same<?> value) {
          // BUG: Diagnostic matches: REORDERED_INTERFACES
          take(value);
        }
        void narrower(Narrow<?> value) {
          // BUG: Diagnostic matches: NARROWER_ARRAY_COMPONENT
          take(value);
        }
        void extraComponent(Additional<?> value) {
          // BUG: Diagnostic matches: ADDITIONAL_INTERSECTION_COMPONENT
          take(value);
        }
        """);
  }

  @Test
  public void omitsNoteWhenStatedArgumentsWouldChangeTheComparedBound() {
    assertMessages(
        Map.of(
            "STATED_ENCLOSING_ARGUMENT",
            """
            incompatible nullability in wildcard upper bound for T of Inner: source has @Nullable List<A> where target requires Object
                source: Outer<String>.Inner<?>
                                            ^
                target: Outer<String>.Inner<? extends Object>
                                                      ^^^^^^
            """,
            "UNSTATED_ENCLOSING_ARGUMENT",
            """
            incompatible nullability in wildcard upper bound for T of Inner: source has @Nullable List<A> where target requires Object
                source: Outer<?>.Inner<?>
                                       ^ implicit upper bound: @Nullable List<A> (from T of Inner)
                target: Outer<?>.Inner<? extends Object>
                                                 ^^^^^^
                note: A is the first type argument of Outer.
            """),
        """
        static class Outer<A extends @Nullable Object> {
          class Inner<T extends @Nullable List<A>> {}
        }
        static void takeInner(Outer<String>.Inner<? extends Object> value) {}
        static void takeUnstated(Outer<?>.Inner<? extends Object> value) {}
        void enclosed(Outer<String>.Inner<?> value) {
          // BUG: Diagnostic matches: STATED_ENCLOSING_ARGUMENT
          takeInner(value);
        }
        void unstated(Outer<?>.Inner<?> value) {
          // BUG: Diagnostic matches: UNSTATED_ENCLOSING_ARGUMENT
          takeUnstated(value);
        }
        """);
  }

  @Test
  public void omitsNotesWhenDependentNullnessDiffersFromTheComparedBound() {
    assertMessages(
        Map.of(
            "NONNULL_DEPENDENT_BOUND",
            """
            incompatible nullability in wildcard upper bound for T of NonNullBound: source has @Nullable String where target requires String
                source: NonNullBound<@Nullable String, ?>
                                                       ^
                target: NonNullBound<@Nullable String, ? extends String>
                                                                 ^^^^^^
            """,
            "NONNULL_ARGUMENT_IN_BOUND",
            """
            incompatible nullability in wildcard upper bound for T of NonNullArgument: source has @Nullable List<@Nullable String> where target requires List<String>
                source: NonNullArgument<@Nullable String, ?>
                                                          ^
                target: NonNullArgument<@Nullable String, ? extends List<String>>
                                                                    ^^^^^^^^^^^^
            """,
            "NULLABLE_ARGUMENT_IN_BOUND",
            """
            incompatible nullability in wildcard upper bound for T of NullableArgument: source has @Nullable List<String> where target requires List<String>
                source: NullableArgument<String, ?>
                                                 ^
                target: NullableArgument<String, ? extends List<String>>
                                                           ^^^^^^^^^^^^
            """),
        """
        static class NonNullBound<X extends @Nullable Object, T extends @NonNull X> {}
        static class NonNullArgument<X extends @Nullable Object, T extends @Nullable List<@NonNull X>> {}
        static class NullableArgument<X extends @Nullable Object, T extends @Nullable List<@Nullable X>> {}
        static class NullableBound<X extends @Nullable Object, T extends @Nullable X> {}
        void nonNullDependentBound(NonNullBound<@Nullable String, ?> source) {
          // BUG: Diagnostic matches: NONNULL_DEPENDENT_BOUND
          NonNullBound<@Nullable String, ? extends String> target = source;
        }
        void nonNullArgument(NonNullArgument<@Nullable String, ?> source) {
          // BUG: Diagnostic matches: NONNULL_ARGUMENT_IN_BOUND
          NonNullArgument<@Nullable String, ? extends List<String>> target = source;
        }
        void nullableArgument(NullableArgument<String, ?> source) {
          // BUG: Diagnostic matches: NULLABLE_ARGUMENT_IN_BOUND
          NullableArgument<String, ? extends List<String>> target = source;
        }
        void compatible(NullableBound<String, ?> source) {
          NullableBound<String, ? extends String> target = source;
        }
        """);
  }

  @Test
  public void aCaptureInSeveralBoundArgumentsKeepsItsParameterName() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of Shared: source has @Nullable Pair<capture of ?, capture of ?> where target requires Pair<?, ?>
            source: Shared<?>
                           ^ implicit upper bound: @Nullable Pair<T, T> (from T of Shared)
            target: Shared<? extends Pair<?, ?>>
                                     ^^^^^^^^^^
        """,
        """
        interface Pair<A, B> {}
        static class Shared<T extends @Nullable Pair<T, T>> {}
        static void take(Shared<? extends Pair<?, ?>> value) {}
        void test(Shared<?> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }

  @Test
  public void caretNamesAnAlreadySubstitutedBoundInAnInnerClass() {
    assertMessages(
        Map.of(
            "SAME_HOLDER",
            """
            incompatible nullability in wildcard upper bound for U of Independent: source has @Nullable List<Integer> where target requires Object
                source: Outer<String>.Independent<Integer, ?>
                                                           ^ implicit upper bound: @Nullable List<Integer> (from U of Independent)
                target: Outer<String>.Independent<Integer, ? extends Object>
                                                                     ^^^^^^
            """,
            "SUBCLASS_HOLDER",
            """
            incompatible nullability in wildcard upper bound for U of Independent: source has @Nullable List<Integer> where target requires Object
                source: Aligned<?>
                                ^ implicit upper bound: @Nullable List<Integer> (from U of Aligned)
                target: Outer<String>.Independent<Integer, ? extends Object>
                                                                     ^^^^^^
            """),
        """
        static class Outer<A extends @Nullable Object> {
          class Independent<B extends @Nullable Object, U extends @Nullable List<B>> {}
        }
        static class Aligned<U extends @Nullable List<Integer>>
            extends Outer<String>.Independent<Integer, U> {
          Aligned(Outer<String> outer) { outer.super(); }
        }
        static void take(Outer<String>.Independent<Integer, ? extends Object> value) {}
        void sameHolder(Outer<String>.Independent<Integer, ?> value) {
          // BUG: Diagnostic matches: SAME_HOLDER
          take(value);
        }
        void subclassHolder(Aligned<?> value) {
          // BUG: Diagnostic matches: SUBCLASS_HOLDER
          take(value);
        }
        """);
  }

  @Test
  public void boundProvenancePreservesParametricNullnessOfTypeVariableUses() {
    assertMessages(
        Map.of(
            "PROJECTED_NULLABLE_CAPABLE_VARIABLE",
            """
            incompatible nullability in wildcard upper bound for T of Base: source has @Nullable List<@Nullable String> where target requires List<@Nullable String>
                source: Sub<@Nullable String, ?>
                                              ^
                target: Base<@Nullable String, ? extends List<@Nullable String>>
                                                         ^^^^^^^^^^^^^^^^^^^^^^
            """,
            "UNPROJECTED_NULLABLE_CAPABLE_VARIABLE",
            """
            incompatible nullability in wildcard upper bound for T of Base: source has @Nullable List<@Nullable String> where target requires List<@Nullable String>
                source: Exact<@Nullable String, ?>
                                                ^ implicit upper bound: @Nullable List<@Nullable String> (from U of Exact)
                target: Base<@Nullable String, ? extends List<@Nullable String>>
                                                         ^^^^^^^^^^^^^^^^^^^^^^
            """,
            "PROJECTED_NON_NULL_BOUNDED_VARIABLE",
            """
            incompatible nullability in wildcard upper bound for T of NonNullBase: source has @Nullable Map<String, String> where target requires Map<String, String>
                source: NonNullSub<String, ?>
                                           ^ implicit upper bound: @Nullable Map<String, String> (from U of NonNullSub)
                target: NonNullBase<String, ? extends Map<String, String>>
                                                      ^^^^^^^^^^^^^^^^^^^
            """),
        """
        static class Base<A extends @Nullable Object, T extends @Nullable List<A>> {}
        static class Sub<A extends @Nullable Object, U extends @Nullable List<@NonNull A>>
            extends Base<A, U> {}
        static class Exact<A extends @Nullable Object, U extends @Nullable List<A>>
            extends Base<A, U> {}
        static void take(Base<@Nullable String, ? extends List<@Nullable String>> b) {}
        void projected(Sub<@Nullable String, ?> sub) {
          // BUG: Diagnostic matches: PROJECTED_NULLABLE_CAPABLE_VARIABLE
          take(sub);
        }
        void unprojected(Exact<@Nullable String, ?> exact) {
          // BUG: Diagnostic matches: UNPROJECTED_NULLABLE_CAPABLE_VARIABLE
          take(exact);
        }
        static class NonNullBase<A extends Object, T extends @Nullable Map<A, A>> {}
        static class NonNullSub<A extends Object, U extends @Nullable Map<@NonNull A, @NonNull A>>
            extends NonNullBase<A, U> {}
        static void takeNonNull(NonNullBase<String, ? extends Map<String, String>> b) {}
        void nonNullBounded(NonNullSub<String, ?> sub) {
          // BUG: Diagnostic matches: PROJECTED_NON_NULL_BOUNDED_VARIABLE
          takeNonNull(sub);
        }
        """);
  }

  @Test
  public void differingArgumentsOfAnEnclosingTypeChangeTheComparedBound() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of InnerBase: source has Owner<@Nullable String>.@Nullable Child where target requires Owner<@Nullable String>.Child
            source: InnerSub<?>
                             ^
            target: InnerBase<? extends Owner<@Nullable String>.Child>
                                        ^^^^^^^^^^^^^^^^^^^^^^^^^^^^^
        """,
        """
        static class Owner<A extends @Nullable Object> { class Child {} }
        static class InnerBase<T extends Owner<@Nullable String>.@Nullable Child> {}
        static class InnerSub<U extends Owner<String>.@Nullable Child> extends InnerBase<U> {}
        static void takeInnerBase(InnerBase<? extends Owner<@Nullable String>.Child> b) {}
        void differingEnclosingType(InnerSub<?> sub) {
          // BUG: Diagnostic matches: MESSAGE
          takeInnerBase(sub);
        }
        """);
  }

  // A List<?> passed to Collection.addAll, as issue #1822 reported it. The message used to print
  // the two types and that List<?> is a subtype of Collection<?>, which read as a contradiction.
  @Test
  public void anUnboundedWildcardNamesTheTypeParameterItsUpperBoundComesFrom() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for E of Collection: source has @Nullable Object where target requires Object
            source: List<?>
                         ^ implicit upper bound: @Nullable Object (from E of List)
            target: Collection<? extends Object>
                                         ^^^^^^
        """,
        """
        Collection<Object> copy(List<?> list) {
          List<Object> result = new ArrayList<>();
          // BUG: Diagnostic matches: MESSAGE
          result.addAll(list);
          return result;
        }
        Collection<Object> copyNonNull(List<? extends Object> list) {
          List<Object> result = new ArrayList<>();
          result.addAll(list);
          return result;
        }
        static void takeNullable(Collection<? extends @Nullable Object> c) {}
        void nullableTarget(List<?> list) {
          takeNullable(list);
        }
        """);
  }

  @Test
  public void theCaretIdentifiesTheMiddleWildcardAmongOtherTypeArguments() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for B of Triple: source has @Nullable Object where target requires Object
            source: Triple<String, ?, List<String>>
                                   ^ implicit upper bound: @Nullable Object (from B of Triple)
            target: Triple<String, ? extends Object, ?>
                                             ^^^^^^
        """,
        """
        static class Triple<A extends @Nullable Object, B extends @Nullable Object, C extends @Nullable Object> {}
        static void take(Triple<String, ? extends Object, ?> t) {}
        void test(Triple<String, ?, List<String>> t) {
          // BUG: Diagnostic matches: MESSAGE
          take(t);
        }
        """);
  }

  @Test
  public void theCaretShowsTheBoundWithTheOtherTypeArgumentsSubstituted() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for B of Foo: source has @Nullable List<String> where target requires List<String>
            source: Foo<String, ?>
                                ^ implicit upper bound: @Nullable List<String> (from B of Foo)
            target: Foo<String, ? extends List<String>>
                                          ^^^^^^^^^^^^
        """,
        """
        static class Foo<A extends @Nullable Object, B extends @Nullable List<A>> {}
        static void take(Foo<String, ? extends List<String>> f) {}
        void test(Foo<String, ?> f) {
          // BUG: Diagnostic matches: MESSAGE
          take(f);
        }
        """);
  }

  @Test
  public void aSuperBoundedWildcardNamesTheTypeParameterItsUpperBoundComesFrom() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for E of Collection: source has @Nullable Object where target requires Object
            source: List<? super String>
                         ^^^^^^^^^^^^^^
            target: Collection<? extends Object>
                                         ^^^^^^
            note: the marked ? super String in the source has implicit upper bound @Nullable Object (from E of List).
        """,
        """
        static void take(Collection<? extends Object> c) {}
        void test(List<? super String> list) {
          // BUG: Diagnostic matches: MESSAGE
          take(list);
        }
        """);
  }

  @Test
  public void anExplicitlyWrittenNullableBoundDrawsNoNote() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for E of List: source has @Nullable String where target requires String
            source: List<? extends @Nullable String>
                                   ^^^^^^^^^^^^^^^^
            target: List<? extends String>
                                   ^^^^^^
        """,
        """
        static void take(List<? extends String> l) {}
        void test(List<? extends @Nullable String> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  @Test
  public void noNoteWhereTheUseStatesItsOwnNullness() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of Box: source has @Nullable T where target requires Object
            source: Box<@Nullable T>
                        ^^^^^^^^^^^
            target: Box<? extends Object>
                                  ^^^^^^
        """,
        """
        static class Box<T extends @Nullable Object> {}
        static void takeNonNull(Box<? extends Object> b) {}
        static <T> void theBoundAloneIsAccepted(Box<T> b) {
          takeNonNull(b);
        }
        static <T> void test(Box<@Nullable T> b) {
          // BUG: Diagnostic matches: MESSAGE
          takeNonNull(b);
        }
        """);
  }

  @Test
  public void aWildcardWhoseImplicitBoundHoldsTheMismatchNamesItsTypeParameter() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: Foo<?>
                        ^ implicit upper bound: List<@Nullable String> (from T of Foo)
            target: Foo<? extends List<String>>
                                       ^^^^^^
            path: type argument for T of Foo -> upper bound of wildcard -> type argument for E of List
        """,
        """
        static class Foo<T extends List<@Nullable String>> {}
        static void take(Foo<? extends List<String>> f) {}
        void test(Foo<?> f) {
          // BUG: Diagnostic matches: MESSAGE
          take(f);
        }
        """);
  }

  @Test
  public void aNestedWildcardWhoseImplicitBoundHoldsTheMismatchNamesItsTypeParameter() {
    assertMessage(
        """
        incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
            source: List<Foo<?>>
                             ^ implicit upper bound: List<@Nullable String> (from T of Foo)
            target: List<? extends Foo<? extends List<String>>>
                                                      ^^^^^^
            path: type argument for E of List -> upper bound of wildcard -> type argument for T of Foo -> upper bound of wildcard -> type argument for E of List
        """,
        """
        static class Foo<T extends List<@Nullable String>> {}
        static void take(List<? extends Foo<? extends List<String>>> f) {}
        void test(List<Foo<?>> f) {
          // BUG: Diagnostic matches: MESSAGE
          take(f);
        }
        """);
  }

  @Test
  public void aWildcardInsideAWildcardBoundNamesItsTypeParameter() {
    assertMessages(
        Map.of(
            "WRITTEN",
            """
            incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                source: List<? extends List<?>>
                                            ^ implicit upper bound: @Nullable Object (from E of List)
                target: List<? extends List<? extends Object>>
                                                      ^^^^^^
            """,
            "CAPTURED",
            """
            incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                source: List<capture of ? extends List<?>>
                                                       ^ implicit upper bound: @Nullable Object (from E of List)
                target: List<? extends List<? extends Object>>
                                                      ^^^^^^
            """,
            "CAPTURED_ONE_LEVEL_DOWN",
            """
            incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                source: List<List<capture of ? extends List<?>>>
                                                            ^ implicit upper bound: @Nullable Object (from E of List)
                target: List<? extends List<? extends List<? extends Object>>>
                                                                     ^^^^^^
            """),
        """
        static void take(List<? extends List<? extends Object>> l) {}
        static void takeNested(List<? extends List<? extends List<? extends Object>>> l) {}
        static <T extends @Nullable Object> List<T> same(List<T> l) {
          throw new RuntimeException();
        }
        static <T extends @Nullable Object> List<T> wrap(T t) {
          throw new RuntimeException();
        }
        void written(List<? extends List<?>> l) {
          // BUG: Diagnostic matches: WRITTEN
          take(l);
        }
        void captured(List<? extends List<?>> l) {
          // BUG: Diagnostic matches: CAPTURED
          take(same(l));
        }
        void capturedOneLevelDown(List<? extends List<?>> l) {
          // BUG: Diagnostic matches: CAPTURED_ONE_LEVEL_DOWN
          takeNested(wrap(same(l)));
        }
        """);
  }

  @Test
  public void aWildcardInsideAnArrayInsideAWildcardBoundNamesItsTypeParameter() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
            source: List<? extends List<?> []>
                                        ^ implicit upper bound: @Nullable Object (from E of List)
            target: List<? extends List<? extends Object> []>
                                                  ^^^^^^
        """,
        """
        static void take(List<? extends List<? extends Object>[]> l) {}
        void test(List<? extends List<?>[]> l) {
          // BUG: Diagnostic matches: MESSAGE
          take(l);
        }
        """);
  }

  // SubBox and SubSubBox bound T by a non-null Object, while the check compares the @Nullable
  // bound of Box and reports a false positive (#2206). CAPTURED_IN_A_SUBCLASS and
  // CAPTURED_TWO_SUBCLASSES_DOWN get no note, since it would attribute the bound the check compared
  // to a T that declares another.
  @Test
  public void aCapturedWildcardNamesTheTypeParameterOnlyWhereItInstantiatesIt() {
    assertMessages(
        Map.of(
            "CAPTURED_FROM_AN_UNANNOTATED_CLASS",
            """
            incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                source: Legacy<capture of ?>
                               ^^^^^^^^^^^^
                target: Legacy<? extends Object>
                                         ^^^^^^
                note: capture of ? is the captured type argument for T of Legacy, whose upper bound is @Nullable Object; the bound is @Nullable because Legacy is unannotated.
            """,
            "CAPTURED_IN_A_SUBCLASS",
            """
            incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                source: SubBox<capture of ?>
                               ^^^^^^^^^^^^
                target: Box<? extends Object>
                                      ^^^^^^
            """,
            "CAPTURED_TWO_SUBCLASSES_DOWN",
            """
            incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                source: SubSubBox<capture of ?>
                                  ^^^^^^^^^^^^
                target: Box<? extends Object>
                                      ^^^^^^
            """,
            "CAPTURED_WHERE_WRITTEN",
            """
            incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                source: Box<capture of ?>
                            ^^^^^^^^^^^^
                target: Box<? extends Object>
                                      ^^^^^^
                note: capture of ? is the captured type argument for T of Box, whose upper bound is @Nullable Object.
            """,
            "SUBSTITUTED_INTO_ANOTHER_CLASS",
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
            "SUBSTITUTED_WITH_A_BOUND_ON_ANOTHER_CAPTURE",
            """
            incompatible nullability in wildcard upper bound for V of Map: source has @Nullable List<capture of ?> where target requires List<?>
                source: Map<capture of ?, capture of ?>
                                          ^^^^^^^^^^^^
                target: Map<?, ? extends List<?>>
                                         ^^^^^^^
            """,
            "SUBSTITUTED_WITH_A_BOUND_ON_A_METHOD_TYPE_VARIABLE",
            """
            incompatible nullability in wildcard upper bound for V of Map: source has @Nullable List<U> where target requires List<?>
                source: Map<U, capture of ?>
                               ^^^^^^^^^^^^
                target: Map<?, ? extends List<?>>
                                         ^^^^^^^
                note: capture of ? is a captured wildcard whose upper bound is @Nullable List<U>.
            """,
            "SUBSTITUTED_WITH_A_BOUND_ON_A_TYPE_VARIABLE_OF_A_CLASS_NOT_PRINTED",
            """
            incompatible nullability in wildcard upper bound for V of Map: source has @Nullable List<V> where target requires List<?>
                source: Map<V, capture of ?>
                               ^^^^^^^^^^^^
                target: Map<?, ? extends List<?>>
                                         ^^^^^^^
                note: capture of ? is a captured wildcard whose upper bound is @Nullable List<V>.
            """,
            "EARLIER_VIEW",
            """
            incompatible nullability in wildcard upper bound for E of Collection: source has @Nullable Object where target requires Object
                source: List<?>
                             ^ implicit upper bound: @Nullable Object (from E of List)
                target: Collection<? extends Object>
                                             ^^^^^^
            """,
            "SUBSTITUTED_AFTER_AN_EARLIER_VIEW",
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
            """),
        """
        static class Box<T extends @Nullable Object> {}
        static void takeBox(Box<? extends Object> b) {}
        static Box<?> make() {
          throw new RuntimeException();
        }
        @NullUnmarked
        static class Legacy<T> {}
        @NullUnmarked
        static Legacy<?> makeLegacy() {
          throw new RuntimeException();
        }
        static void takeLegacy(Legacy<? extends Object> l) {}
        void capturedFromAnUnannotatedClass() {
          // BUG: Diagnostic matches: CAPTURED_FROM_AN_UNANNOTATED_CLASS
          takeLegacy(makeLegacy());
        }
        static class SubBox<T> extends Box<T> {}
        static SubBox<?> makeSubBox() {
          throw new RuntimeException();
        }
        void capturedInASubclass() {
          // BUG: Diagnostic matches: CAPTURED_IN_A_SUBCLASS
          takeBox(makeSubBox());
        }
        static class SubSubBox<T> extends SubBox<T> {}
        static SubSubBox<?> makeSubSubBox() {
          throw new RuntimeException();
        }
        void capturedTwoSubclassesDown() {
          // BUG: Diagnostic matches: CAPTURED_TWO_SUBCLASSES_DOWN
          takeBox(makeSubSubBox());
        }
        void capturedWhereWritten() {
          // BUG: Diagnostic matches: CAPTURED_WHERE_WRITTEN
          takeBox(make());
        }
        static <T extends @Nullable Object> Map<T, T> duplicate(List<T> x) {
          throw new RuntimeException();
        }
        static void takeMap(Map<? extends Object, ? extends Object> m) {}
        void substitutedIntoAnotherClass(List<?> l) {
          // BUG: Diagnostic matches: SUBSTITUTED_INTO_ANOTHER_CLASS
          takeMap(duplicate(l));
        }
        static class Dep<A extends @Nullable Object, B extends @Nullable List<A>> {}
        static Dep<?, ?> makeDep() {
          throw new RuntimeException();
        }
        static <X extends @Nullable Object, Y extends @Nullable List<X>> Map<X, Y> toMap(Dep<X, Y> d) {
          throw new RuntimeException();
        }
        static void takeMapOfLists(Map<?, ? extends List<?>> m) {}
        void substitutedWithABoundOnAnotherCapture() {
          // BUG: Diagnostic matches: SUBSTITUTED_WITH_A_BOUND_ON_ANOTHER_CAPTURE
          takeMapOfLists(toMap(makeDep()));
        }
        <U> void substitutedWithABoundOnAMethodTypeVariable(Dep<U, ?> d) {
          // BUG: Diagnostic matches: SUBSTITUTED_WITH_A_BOUND_ON_A_METHOD_TYPE_VARIABLE
          takeMapOfLists(toMap(d));
        }
        static class Host<V> {
          void substitutedWithABoundOnATypeVariableOfAClassNotPrinted(Dep<V, ?> d) {
            // BUG: Diagnostic matches: SUBSTITUTED_WITH_A_BOUND_ON_A_TYPE_VARIABLE_OF_A_CLASS_NOT_PRINTED
            takeMapOfLists(toMap(d));
          }
        }
        static void takeCollection(Collection<? extends Object> c) {}
        void substitutedAfterAnEarlierView(List<?> l) {
          // BUG: Diagnostic matches: EARLIER_VIEW
          takeCollection(l);
          // BUG: Diagnostic matches: SUBSTITUTED_AFTER_AN_EARLIER_VIEW
          takeMap(duplicate(l));
        }
        """);
  }

  @Test
  public void aNoteSaysTheBoundIsNullableBecauseTheClassWhoseBoundTheCheckComparedIsUnannotated() {
    assertMessages(
        Map.ofEntries(
            Map.entry(
                "UNANNOTATED_SUBCLASS_OF_AN_ANNOTATED_CLASS",
                """
                incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                    source: LegacySub<?>
                                      ^ implicit upper bound: @Nullable Object (from T of LegacySub)
                    target: Box<? extends Object>
                                          ^^^^^^
                """),
            Map.entry(
                "CAPTURED_IN_AN_UNANNOTATED_SUBCLASS_OF_AN_ANNOTATED_CLASS",
                """
                incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                    source: LegacySub<capture of ?>
                                      ^^^^^^^^^^^^
                    target: Box<? extends Object>
                                          ^^^^^^
                    note: capture of ? is the captured type argument for T of LegacySub, whose upper bound is @Nullable Object.
                """),
            Map.entry(
                "UNANNOTATED_SUBCLASS_WITH_A_PARAMETERIZED_BOUND",
                """
                incompatible nullability in wildcard upper bound for T of ListBox: source has @Nullable List<String> where target requires List<String>
                    source: LegacyListSub<?>
                                          ^ implicit upper bound: @Nullable List<String> (from T of LegacyListSub)
                    target: ListBox<? extends List<String>>
                                              ^^^^^^^^^^^^
                """),
            Map.entry(
                "ANNOTATED_SUBCLASS_OF_AN_UNANNOTATED_CLASS",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: NullableSub<?>
                                        ^ implicit upper bound: @Nullable Object (from T of NullableSub)
                    target: Legacy<? extends Object>
                                             ^^^^^^
                """),
            Map.entry(
                "UNANNOTATED_SUBCLASS_OF_AN_UNANNOTATED_CLASS",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: LegacySubOfLegacy<?>
                                              ^ implicit upper bound: @Nullable Object (from T of LegacySubOfLegacy)
                    target: Legacy<? extends Object>
                                             ^^^^^^
                    note: the bound is @Nullable because Legacy is unannotated
                """),
            Map.entry(
                "UNANNOTATED_CLASS_WITH_AN_EXPLICITLY_NULLABLE_BOUND",
                """
                incompatible nullability in wildcard upper bound for T of ExplicitLegacy: source has @Nullable Object where target requires Object
                    source: ExplicitLegacy<?>
                                           ^ implicit upper bound: @Nullable Object (from T of ExplicitLegacy)
                    target: ExplicitLegacy<? extends Object>
                                                     ^^^^^^
                """),
            Map.entry(
                "UNANNOTATED_SUBCLASS_WITH_AN_EXPLICITLY_NULLABLE_BOUND",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: ExplicitLegacySub<?>
                                              ^ implicit upper bound: @Nullable Object (from T of ExplicitLegacySub)
                    target: Legacy<? extends Object>
                                             ^^^^^^
                """),
            Map.entry(
                "UNANNOTATED_CLASS_WITH_AN_IMPLICITLY_NULLABLE_INNER_CLASS_BOUND",
                """
                incompatible nullability in wildcard upper bound for T of InnerLegacy: source has Outer.@Nullable Inner where target requires Outer.Inner
                    source: InnerLegacy<?>
                                        ^ implicit upper bound: Outer.@Nullable Inner (from T of InnerLegacy)
                    target: InnerLegacy<? extends Outer.Inner>
                                                  ^^^^^^^^^^^
                    note: the bound is @Nullable because InnerLegacy is unannotated
                """),
            Map.entry(
                "UNANNOTATED_CLASS_WITH_A_BOUND_ON_A_NULLABLE_TYPE_ARGUMENT",
                """
                incompatible nullability in wildcard upper bound for B of DepLegacy: source has @Nullable String where target requires Object
                    source: DepLegacy<@Nullable String, capture of ?>
                                                        ^^^^^^^^^^^^
                    target: DepLegacy<?, ? extends Object>
                                                   ^^^^^^
                    note: capture of ? is the captured type argument for B of DepLegacy, whose upper bound is @Nullable String.
                """),
            Map.entry(
                "UNANNOTATED_CLASS_WITH_A_BOUND_IN_A_GENERIC_ENCLOSING_TYPE",
                """
                incompatible nullability in wildcard upper bound for T of GenericInnerLegacy: source has GenericOuter<String>.@Nullable Inner where target requires GenericOuter<String>.Inner
                    source: GenericInnerLegacy<?>
                                               ^ implicit upper bound: GenericOuter<String>.@Nullable Inner (from T of GenericInnerLegacy)
                    target: GenericInnerLegacy<? extends GenericOuter<String>.Inner>
                                                         ^^^^^^^^^^^^^^^^^^^^^^^^^^
                    note: the bound is @Nullable because GenericInnerLegacy is unannotated
                """),
            Map.entry(
                "UNANNOTATED_CLASS_WITH_A_NON_NULL_BOUND",
                """
                incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                    source: NonNullLegacy<?>
                                          ^ implicit upper bound: List<@Nullable String> (from T of NonNullLegacy)
                    target: NonNullLegacy<? extends List<String>>
                                                         ^^^^^^
                    path: type argument for T of NonNullLegacy -> upper bound of wildcard -> type argument for E of List
                """),
            Map.entry(
                "UNBOUNDED",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: Legacy<?>
                                   ^ implicit upper bound: @Nullable Object (from T of Legacy)
                    target: Legacy<? extends Object>
                                             ^^^^^^
                    note: the bound is @Nullable because Legacy is unannotated
                """),
            Map.entry(
                "UNBOUNDED_IN_AN_ASSIGNMENT",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: Legacy<?>
                                   ^ implicit upper bound: @Nullable Object (from T of Legacy)
                    target: Legacy<? extends Object>
                                             ^^^^^^
                    note: the bound is @Nullable because Legacy is unannotated
                """),
            Map.entry(
                "SUPER_BOUNDED",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: Legacy<? super String>
                                   ^^^^^^^^^^^^^^
                    target: Legacy<? extends Object>
                                             ^^^^^^
                    note: the marked ? super String in the source has implicit upper bound @Nullable Object (from T of Legacy); the bound is @Nullable because Legacy is unannotated.
                """),
            Map.entry(
                "CAPTURED",
                """
                incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
                    source: Legacy<capture of ?>
                                   ^^^^^^^^^^^^
                    target: Legacy<? extends Object>
                                             ^^^^^^
                    note: capture of ? is the captured type argument for T of Legacy, whose upper bound is @Nullable Object; the bound is @Nullable because Legacy is unannotated.
                """),
            Map.entry(
                "UNANNOTATED_CLASS_DIFFERING_BELOW_ITS_IMPLICITLY_NULLABLE_BOUND",
                """
                incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                    source: NestedLegacy<?>
                                         ^ implicit upper bound: @Nullable List<@Nullable String> (from T of NestedLegacy)
                    target: NestedLegacy<? extends @Nullable List<String>>
                                                                  ^^^^^^
                    path: type argument for T of NestedLegacy -> upper bound of wildcard -> type argument for E of List
                """),
            Map.entry(
                "CAPTURED_IN_AN_UNANNOTATED_CLASS_DIFFERING_BELOW_ITS_IMPLICITLY_NULLABLE_BOUND",
                """
                incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                    source: NestedLegacy<capture of ?>
                                         ^^^^^^^^^^^^
                    target: NestedLegacy<? extends @Nullable List<String>>
                                                                  ^^^^^^
                    path: type argument for T of NestedLegacy -> upper bound of wildcard -> type argument for E of List
                    note: capture of ? is the captured type argument for T of NestedLegacy, whose upper bound is @Nullable List<@Nullable String>.
                """),
            Map.entry(
                "ANNOTATED",
                """
                incompatible nullability in wildcard upper bound for T of Box: source has @Nullable Object where target requires Object
                    source: Box<?>
                                ^ implicit upper bound: @Nullable Object (from T of Box)
                    target: Box<? extends Object>
                                          ^^^^^^
                """)),
        """
        @NullUnmarked
        static class Legacy<T> {}
        @NullUnmarked
        static Legacy<?> makeLegacy() {
          throw new RuntimeException();
        }
        static void takeLegacy(Legacy<? extends Object> l) {}
        void unbounded(Legacy<?> l) {
          // BUG: Diagnostic matches: UNBOUNDED
          takeLegacy(l);
        }
        void unboundedInAnAssignment(Legacy<?> l) {
          // BUG: Diagnostic matches: UNBOUNDED_IN_AN_ASSIGNMENT
          Legacy<? extends Object> x = l;
          x.hashCode();
        }
        void superBounded(Legacy<? super String> l) {
          // BUG: Diagnostic matches: SUPER_BOUNDED
          takeLegacy(l);
        }
        void captured() {
          // BUG: Diagnostic matches: CAPTURED
          takeLegacy(makeLegacy());
        }
        static class Box<T extends @Nullable Object> {}
        static void takeBox(Box<? extends Object> b) {}
        void annotated(Box<?> b) {
          // BUG: Diagnostic matches: ANNOTATED
          takeBox(b);
        }
        @NullUnmarked
        static class LegacySub<T> extends Box<T> {}
        void unannotatedSubclassOfAnAnnotatedClass(LegacySub<?> s) {
          // BUG: Diagnostic matches: UNANNOTATED_SUBCLASS_OF_AN_ANNOTATED_CLASS
          takeBox(s);
        }
        @NullUnmarked
        static LegacySub<?> makeLegacySub() {
          throw new RuntimeException();
        }
        void capturedInAnUnannotatedSubclassOfAnAnnotatedClass() {
          // BUG: Diagnostic matches: CAPTURED_IN_AN_UNANNOTATED_SUBCLASS_OF_AN_ANNOTATED_CLASS
          takeBox(makeLegacySub());
        }
        static class ListBox<T extends @Nullable List<String>> {}
        @NullUnmarked
        static class LegacyListSub<T extends List<String>> extends ListBox<T> {}
        static void takeListBox(ListBox<? extends List<String>> b) {}
        void unannotatedSubclassWithAParameterizedBound(LegacyListSub<?> s) {
          // BUG: Diagnostic matches: UNANNOTATED_SUBCLASS_WITH_A_PARAMETERIZED_BOUND
          takeListBox(s);
        }
        static class NullableSub<T extends @Nullable Object> extends Legacy<T> {}
        void annotatedSubclassOfAnUnannotatedClass(NullableSub<?> s) {
          // BUG: Diagnostic matches: ANNOTATED_SUBCLASS_OF_AN_UNANNOTATED_CLASS
          takeLegacy(s);
        }
        @NullUnmarked
        static class LegacySubOfLegacy<T> extends Legacy<T> {}
        @NullUnmarked
        static class NonNullLegacy<T extends @NonNull List<@Nullable String>> {}
        static void takeNonNullLegacy(NonNullLegacy<? extends List<String>> l) {}
        @NullUnmarked
        static class ExplicitLegacy<T extends @Nullable Object> {}
        static void takeExplicitLegacy(ExplicitLegacy<? extends Object> l) {}
        void unannotatedClassWithAnExplicitlyNullableBound(ExplicitLegacy<?> l) {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_WITH_AN_EXPLICITLY_NULLABLE_BOUND
          takeExplicitLegacy(l);
        }
        @NullUnmarked
        static class ExplicitLegacySub<T extends @Nullable Object> extends Legacy<T> {}
        void unannotatedSubclassWithAnExplicitlyNullableBound(ExplicitLegacySub<?> s) {
          // BUG: Diagnostic matches: UNANNOTATED_SUBCLASS_WITH_AN_EXPLICITLY_NULLABLE_BOUND
          takeLegacy(s);
        }
        static class Outer {
          class Inner {}
        }
        @NullUnmarked
        static class InnerLegacy<T extends Outer.Inner> {}
        static void takeInnerLegacy(InnerLegacy<? extends Outer.Inner> l) {}
        void unannotatedClassWithAnImplicitlyNullableInnerClassBound(InnerLegacy<?> l) {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_WITH_AN_IMPLICITLY_NULLABLE_INNER_CLASS_BOUND
          takeInnerLegacy(l);
        }
        @NullUnmarked
        static class DepLegacy<A, B extends A> {}
        static DepLegacy<@Nullable String, ?> makeDepLegacy() {
          throw new RuntimeException();
        }
        static void takeDepLegacy(DepLegacy<?, ? extends Object> d) {}
        void unannotatedClassWithABoundOnANullableTypeArgument() {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_WITH_A_BOUND_ON_A_NULLABLE_TYPE_ARGUMENT
          takeDepLegacy(makeDepLegacy());
        }
        static class GenericOuter<X> {
          class Inner {}
        }
        @NullUnmarked
        static class GenericInnerLegacy<T extends GenericOuter<String>.Inner> {}
        static void takeGenericInnerLegacy(
            GenericInnerLegacy<? extends GenericOuter<String>.Inner> l) {}
        void unannotatedClassWithABoundInAGenericEnclosingType(GenericInnerLegacy<?> l) {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_WITH_A_BOUND_IN_A_GENERIC_ENCLOSING_TYPE
          takeGenericInnerLegacy(l);
        }
        void unannotatedClassWithANonNullBound(NonNullLegacy<?> l) {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_WITH_A_NON_NULL_BOUND
          takeNonNullLegacy(l);
        }
        void unannotatedSubclassOfAnUnannotatedClass(LegacySubOfLegacy<?> s) {
          // BUG: Diagnostic matches: UNANNOTATED_SUBCLASS_OF_AN_UNANNOTATED_CLASS
          takeLegacy(s);
        }
        @NullUnmarked
        static class NestedLegacy<T extends List<@Nullable String>> {}
        @NullUnmarked
        static NestedLegacy<?> makeNestedLegacy() {
          throw new RuntimeException();
        }
        static void takeNestedLegacy(NestedLegacy<? extends @Nullable List<String>> l) {}
        void unannotatedClassDifferingBelowItsImplicitlyNullableBound(NestedLegacy<?> l) {
          // BUG: Diagnostic matches: UNANNOTATED_CLASS_DIFFERING_BELOW_ITS_IMPLICITLY_NULLABLE_BOUND
          takeNestedLegacy(l);
        }
        void capturedInAnUnannotatedClassDifferingBelowItsImplicitlyNullableBound() {
          // BUG: Diagnostic matches: CAPTURED_IN_AN_UNANNOTATED_CLASS_DIFFERING_BELOW_ITS_IMPLICITLY_NULLABLE_BOUND
          takeNestedLegacy(makeNestedLegacy());
        }
        """);
  }

  @Test
  public void aCapturedWildcardsBoundNamesTypeParametersRatherThanCaptures() {
    assertMessages(
        Map.of(
            "SELF",
            """
            incompatible nullability in wildcard upper bound for T of Self: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
                source: Self<capture of ?>
                             ^^^^^^^^^^^^
                target: Self<? extends Comparable<?>>
                                       ^^^^^^^^^^^^^
                note: capture of ? is the captured type argument for T of Self, whose upper bound is @Nullable Comparable<T>.
            """,
            "SUBCLASS_DECLARING_THE_SAME_BOUND",
            """
            incompatible nullability in wildcard upper bound for T of Self: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
                source: SubSelf<capture of ?>
                                ^^^^^^^^^^^^
                target: Self<? extends Comparable<?>>
                                       ^^^^^^^^^^^^^
                note: capture of ? is the captured type argument for U of SubSelf, whose upper bound is @Nullable Comparable<U>.
            """,
            "SUBCLASS_DECLARING_ANOTHER_BOUND",
            """
            incompatible nullability in wildcard upper bound for T of Self: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
                source: NonNullSubSelf<capture of ?>
                                       ^^^^^^^^^^^^
                target: Self<? extends Comparable<?>>
                                       ^^^^^^^^^^^^^
            """,
            "BELOW_ROOT_NAMES_NO_HOLDER",
            """
            incompatible nullability in nested wildcard upper bound for T of Self: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
                source: List<SelfSub>
                target: List<? extends Base<? extends Self<? extends Comparable<?>>>>
                                                                     ^^^^^^^^^^^^^
                path: type argument for E of List -> upper bound of wildcard -> type argument for B of Base -> upper bound of wildcard -> type argument for T of Self -> upper bound of wildcard
            """,
            "INNER",
            """
            incompatible nullability in wildcard upper bound for I of Inner: source has @Nullable List<O> where target requires List<?>
                source: Outer<capture of ?>.Inner<capture of ?>
                                                  ^^^^^^^^^^^^
                target: Outer<?>.Inner<? extends List<?>>
                                                 ^^^^^^^
                note: capture of ? is the captured type argument for I of Inner, whose upper bound is @Nullable List<O>.
                note: O is the first type argument of Outer.
            """,
            "INNER_SUBCLASS",
            """
            incompatible nullability in wildcard upper bound for I of Inner: source has @Nullable List<O> where target requires List<?>
                source: Outer<capture of ?>.NonNullInner<capture of ?>
                                                         ^^^^^^^^^^^^
                target: Outer<?>.Inner<? extends List<?>>
                                                 ^^^^^^^
            """,
            "WILDCARD_IN_BOUND",
            """
            incompatible nullability in wildcard upper bound for B of Dep: source has @Nullable List<? extends capture of ?> where target requires List<?>
                source: Dep<capture of ?, capture of ?>
                                          ^^^^^^^^^^^^
                target: Dep<?, ? extends List<?>>
                                         ^^^^^^^
                note: capture of ? is the captured type argument for B of Dep, whose upper bound is @Nullable List<? extends A>.
                note: A is the first type argument of Dep.
            """,
            "ARRAY_IN_BOUND",
            """
            incompatible nullability in wildcard upper bound for B of ArrayDep: source has @Nullable List<capture of ? []> where target requires List<?>
                source: ArrayDep<capture of ?, capture of ?>
                                               ^^^^^^^^^^^^
                target: ArrayDep<?, ? extends List<?>>
                                              ^^^^^^^
                note: capture of ? is the captured type argument for B of ArrayDep, whose upper bound is @Nullable List<A []>.
                note: A is the first type argument of ArrayDep.
            """,
            "CAPTURE_OF_ANOTHER_TYPE_IN_BOUND",
            """
            incompatible nullability in wildcard upper bound for B of Dep: source has @Nullable List<? extends List<capture of ?>> where target requires List<?>
                source: Dep<List<capture of ?>, capture of ?>
                                                ^^^^^^^^^^^^
                target: Dep<?, ? extends List<?>>
                                         ^^^^^^^
            """),
        """
        static class Self<T extends @Nullable Comparable<T>> {}
        static Self<?> makeSelf() {
          throw new RuntimeException();
        }
        static void takeSelf(Self<? extends Comparable<?>> s) {}
        void self() {
          // BUG: Diagnostic matches: SELF
          takeSelf(makeSelf());
        }
        static class SubSelf<U extends @Nullable Comparable<U>> extends Self<U> {}
        static SubSelf<?> makeSubSelf() {
          throw new RuntimeException();
        }
        void subclassDeclaringTheSameBound() {
          // BUG: Diagnostic matches: SUBCLASS_DECLARING_THE_SAME_BOUND
          takeSelf(makeSubSelf());
        }
        static class NonNullSubSelf<U extends Comparable<U>> extends Self<U> {}
        static NonNullSubSelf<?> makeNonNullSubSelf() {
          throw new RuntimeException();
        }
        void subclassDeclaringAnotherBound() {
          // BUG: Diagnostic matches: SUBCLASS_DECLARING_ANOTHER_BOUND
          takeSelf(makeNonNullSubSelf());
        }
        static class Base<B> {}
        static class SelfSub extends Base<Self<?>> {}
        static void takeList(List<? extends Base<? extends Self<? extends Comparable<?>>>> l) {}
        void belowRootNamesNoHolder(List<SelfSub> l) {
          // BUG: Diagnostic matches: BELOW_ROOT_NAMES_NO_HOLDER
          takeList(l);
        }
        static class Outer<O extends @Nullable Object> {
          class Inner<I extends @Nullable List<O>> {}
          class NonNullInner<J extends List<O>> extends Inner<J> {}
        }
        static Outer<?>.NonNullInner<?> makeNonNullInner() {
          throw new RuntimeException();
        }
        static Outer<?>.Inner<?> makeInner() {
          throw new RuntimeException();
        }
        static void takeInner(Outer<?>.Inner<? extends List<?>> i) {}
        void inner() {
          // BUG: Diagnostic matches: INNER
          takeInner(makeInner());
        }
        void innerSubclass() {
          // BUG: Diagnostic matches: INNER_SUBCLASS
          takeInner(makeNonNullInner());
        }
        static class Dep<A extends @Nullable Object, B extends @Nullable List<? extends A>> {}
        static Dep<?, ?> makeDep() {
          throw new RuntimeException();
        }
        static void takeDep(Dep<?, ? extends List<?>> d) {}
        void wildcardInBound() {
          // BUG: Diagnostic matches: WILDCARD_IN_BOUND
          takeDep(makeDep());
        }
        static class ArrayDep<A extends @Nullable Object, B extends @Nullable List<A[]>> {}
        static ArrayDep<?, ?> makeArrayDep() {
          throw new RuntimeException();
        }
        static void takeArrayDep(ArrayDep<?, ? extends List<?>> d) {}
        void arrayInBound() {
          // BUG: Diagnostic matches: ARRAY_IN_BOUND
          takeArrayDep(makeArrayDep());
        }
        static <T extends @Nullable Object> Dep<T, ?> depOf(T t) {
          throw new RuntimeException();
        }
        static List<?> makeList() {
          throw new RuntimeException();
        }
        void captureOfAnotherTypeInBound() {
          // BUG: Diagnostic matches: CAPTURE_OF_ANOTHER_TYPE_IN_BOUND
          takeDep(depOf(makeList()));
        }
        """);
  }

  @Test
  public void
      aCapturedWildcardGetsNoNoteWhereItsBoundWouldPrintACaptureInsideAnArrayOrAnEnclosingType() {
    assertMessages(
        Map.of(
            "TYPE_PARAMETER_IN_AN_ARRAY",
            """
            incompatible nullability in wildcard upper bound for B of ArrayDep: source has @Nullable List<capture of ? []> where target requires List<?>
                source: ArrayDep<capture of ?, capture of ?>
                                               ^^^^^^^^^^^^
                target: ArrayDep<?, ? extends List<?>>
                                              ^^^^^^^
                note: capture of ? is the captured type argument for B of ArrayDep, whose upper bound is @Nullable List<A []>.
                note: A is the first type argument of ArrayDep.
            """,
            "CAPTURE_IN_AN_ARRAY",
            """
            incompatible nullability in wildcard upper bound for B of ArrayDep: source has @Nullable List<List<capture of ?> []> where target requires List<?>
                source: ArrayDep<List<capture of ?>, capture of ?>
                                                     ^^^^^^^^^^^^
                target: ArrayDep<?, ? extends List<?>>
                                              ^^^^^^^
            """,
            "CAPTURE_IN_A_TWO_DIMENSIONAL_ARRAY",
            """
            incompatible nullability in wildcard upper bound for B of Array2Dep: source has @Nullable List<List<capture of ?> [] []> where target requires List<?>
                source: Array2Dep<List<capture of ?>, capture of ?>
                                                      ^^^^^^^^^^^^
                target: Array2Dep<?, ? extends List<?>>
                                               ^^^^^^^
            """,
            "CAPTURE_IN_AN_ENCLOSING_TYPE",
            """
            incompatible nullability in wildcard upper bound for B of Dep2: source has Outer2<List<capture of ?>>.@Nullable In where target requires Outer2<?>.In
                source: Dep2<List<capture of ?>, capture of ?>
                                                 ^^^^^^^^^^^^
                target: Dep2<?, ? extends Outer2<?>.In>
                                          ^^^^^^^^^^^^
            """),
        """
        static class ArrayDep<A extends @Nullable Object, B extends @Nullable List<A[]>> {}
        static ArrayDep<?, ?> makeArrayDep() {
          throw new RuntimeException();
        }
        static void takeArrayDep(ArrayDep<?, ? extends List<?>> d) {}
        void typeParameterInAnArray() {
          // BUG: Diagnostic matches: TYPE_PARAMETER_IN_AN_ARRAY
          takeArrayDep(makeArrayDep());
        }
        static List<?> makeList() {
          throw new RuntimeException();
        }
        static <T extends @Nullable Object> ArrayDep<T, ?> arrayDepOf(T t) {
          throw new RuntimeException();
        }
        void captureInAnArrayInBound() {
          // BUG: Diagnostic matches: CAPTURE_IN_AN_ARRAY
          takeArrayDep(arrayDepOf(makeList()));
        }
        static class Array2Dep<A extends @Nullable Object, B extends @Nullable List<A[][]>> {}
        static <T extends @Nullable Object> Array2Dep<T, ?> array2DepOf(T t) {
          throw new RuntimeException();
        }
        static void takeArray2Dep(Array2Dep<?, ? extends List<?>> d) {}
        void captureInATwoDimensionalArrayInBound() {
          // BUG: Diagnostic matches: CAPTURE_IN_A_TWO_DIMENSIONAL_ARRAY
          takeArray2Dep(array2DepOf(makeList()));
        }
        static class Outer2<Q extends @Nullable Object> {
          class In {}
        }
        static class Dep2<A extends @Nullable Object, B extends Outer2<A>.@Nullable In> {}
        static <T extends @Nullable Object> Dep2<T, ?> dep2Of(T t) {
          throw new RuntimeException();
        }
        static void takeDep2(Dep2<?, ? extends Outer2<?>.In> d) {}
        void captureInAnEnclosingTypeInBound() {
          // BUG: Diagnostic matches: CAPTURE_IN_AN_ENCLOSING_TYPE
          takeDep2(dep2Of(makeList()));
        }
        """);
  }

  // The check views SubL<?> as Base and compares the @Nullable bound of U, so it reports a false
  // positive (#2206). There is a note naming the holder's own type parameter only where its bound
  // matches the compared bound's types and nullness after substituting type arguments.
  // A subtype of the compared bound with the same nullness, such as @Nullable List<String> for
  // @Nullable Object, gets no note, so TopSub, whose bound TopNested hides the @Nullable type
  // argument of Enclosing, gets none either (#2224).
  @Test
  public void aHolderNoteIsPrintedOnlyWhereItsBoundHasTheNullnessTheCheckCompared() {
    assertMessages(
        Map.ofEntries(
            Map.entry(
                "SUBCLASS_BOUND_IS_NON_NULL",
                """
                incompatible nullability in wildcard upper bound for U of Base: source has @Nullable Object where target requires List<String>
                    source: SubL<?>
                                 ^
                    target: Base<? extends List<String>>
                                           ^^^^^^^^^^^^
                """),
            Map.entry(
                "SUBCLASS_BOUND_INSIDE_A_LIST",
                """
                incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                    source: SubW<?>
                                 ^
                    target: Base<? extends List<? extends Object>>
                                                          ^^^^^^
                    path: type argument for U of Base -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
                """),
            Map.entry(
                "BOUND_HOLDS_A_WILDCARD",
                """
                incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                    source: Wild<?>
                                 ^ implicit upper bound: List<?> (from T of Wild)
                    target: Wild<? extends List<? extends Object>>
                                                          ^^^^^^
                    path: type argument for T of Wild -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
                """),
            Map.entry(
                "BOUND_HOLDS_AN_ARRAY",
                """
                incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                    source: Arr<?>
                                ^ implicit upper bound: List<List<@Nullable String> []> (from T of Arr)
                    target: Arr<? extends List<List<String> []>>
                                                    ^^^^^^
                    path: type argument for T of Arr -> upper bound of wildcard -> type argument for E of List -> component type -> type argument for E of List
                """),
            Map.entry(
                "BOUND_HOLDS_A_LOWER_BOUND",
                """
                incompatible nullability in nested wildcard lower bound for E of List: source has String where target requires a supertype of @Nullable String
                    source: Low<?>
                                ^ implicit upper bound: List<? super String> (from T of Low)
                    target: Low<? extends List<? super @Nullable String>>
                                                       ^^^^^^^^^^^^^^^^
                    path: type argument for T of Low -> upper bound of wildcard -> type argument for E of List -> lower bound of wildcard
                    reason: ? super @Nullable String requires a type argument that allows null, which String does not.
                """),
            Map.entry(
                "BOUND_HOLDS_AN_INNER_CLASS",
                """
                incompatible nullability in nested type argument for E of Outer: source has @Nullable String where target requires String
                    source: In<?>
                               ^ implicit upper bound: Test.Outer<@Nullable String>.Inner (from T of In)
                    target: In<? extends Test.Outer<String>.Inner>
                                                    ^^^^^^
                    path: type argument for T of In -> upper bound of wildcard -> enclosing type -> type argument for E of Outer
                """),
            Map.entry(
                "BOUND_IS_A_SUBCLASS_OF_THE_COMPARED_CLASS",
                """
                incompatible nullability in nested type argument for V of Map: source has @Nullable String where target requires String
                    source: SubColl<?>
                                    ^
                    target: Coll<? extends Map<String, String>>
                                                       ^^^^^^
                    path: type argument for U of Coll -> upper bound of wildcard -> type argument for V of Map
                """),
            Map.entry(
                "SUBCLASS_BOUND_STATES_A_TYPE_ARGUMENT",
                """
                incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                    source: Narrow<?>
                                   ^
                    target: Wide<? extends List<? extends Object>>
                                                          ^^^^^^
                    path: type argument for U of Wide -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
                """),
            Map.entry(
                "SUBCLASS_BOUND_IS_A_SUBTYPE_WITH_THE_SAME_NULLNESS",
                """
                incompatible nullability in wildcard upper bound for U of Base: source has @Nullable Object where target requires Object
                    source: NullableListSub<?>
                                            ^
                    target: Base<? extends Object>
                                           ^^^^^^
                """),
            Map.entry(
                "SUBCLASS_TWO_LEVELS_DOWN_BOUND_IS_A_SUBTYPE_WITH_THE_SAME_NULLNESS",
                """
                incompatible nullability in wildcard upper bound for U of Base: source has @Nullable Object where target requires Object
                    source: NullableListSubSub<?>
                                               ^
                    target: Base<? extends Object>
                                           ^^^^^^
                """),
            Map.entry(
                "SUPER_BOUNDED_IN_A_SUBCLASS_WHOSE_BOUND_IS_A_SUBTYPE",
                """
                incompatible nullability in wildcard upper bound for U of Base: source has @Nullable Object where target requires Object
                    source: NullableListSub<? super ArrayList<String>>
                                            ^^^^^^^^^^^^^^^^^^^^^^^^^
                    target: Base<? extends Object>
                                           ^^^^^^
                """),
            Map.entry(
                "SUBCLASS_BOUND_IS_A_SUBCLASS_OF_AN_INNER_CLASS_BOUND",
                """
                incompatible nullability in wildcard upper bound for T of InnerBase: source has InnerOuter.@Nullable Inner where target requires InnerOuter.Inner
                    source: InnerSub<?>
                                     ^
                    target: InnerBase<? extends InnerOuter.Inner>
                                                ^^^^^^^^^^^^^^^^
                """),
            Map.entry(
                "SUBCLASS_BOUND_DIFFERS_IN_A_NESTED_ANNOTATION",
                """
                incompatible nullability in wildcard upper bound for M of MapBase: source has @Nullable Map<@Nullable String, String> where target requires Object
                    source: MapSub<?>
                                   ^
                    target: MapBase<? extends Object>
                                              ^^^^^^
                """),
            Map.entry(
                "SUBCLASS_BOUND_IS_NULLABLE",
                """
                incompatible nullability in wildcard upper bound for U of Base: source has @Nullable Object where target requires Object
                    source: Sub<?>
                                ^ implicit upper bound: @Nullable Object (from T of Sub)
                    target: Base<? extends Object>
                                           ^^^^^^
                """),
            Map.entry(
                "SUBCLASS_BOUND_IS_A_SUBCLASS_OF_THE_COMPARED_BOUND",
                """
                incompatible nullability in nested type argument for X of Enclosing: source has @Nullable String where target requires String
                    source: TopSub<?>
                                   ^
                    target: Holder<? extends Enclosing<String>.Nested<String>>
                                                       ^^^^^^
                    path: type argument for T of Holder -> upper bound of wildcard -> enclosing type -> type argument for X of Enclosing
                """)),
        """
        static class Base<U extends @Nullable Object> {}
        static class SubL<T extends List<String>> extends Base<T> {}
        static class SubW<T> extends Base<List<T>> {}
        static class Sub<T extends @Nullable Object> extends Base<T> {}
        static void takeList(Base<? extends List<String>> b) {}
        static void takeListOfNonNull(Base<? extends List<? extends Object>> b) {}
        static void takeNonNull(Base<? extends Object> b) {}
        void subclassBoundIsNonNull(SubL<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_IS_NON_NULL
          takeList(s);
        }
        void subclassBoundInsideAList(SubW<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_INSIDE_A_LIST
          takeListOfNonNull(s);
        }
        static class Wild<T extends List<?>> {}
        void boundHoldsAWildcard(Wild<?> w, Wild<? extends List<? extends Object>> t) {
          // BUG: Diagnostic matches: BOUND_HOLDS_A_WILDCARD
          t = w;
        }
        static class Arr<T extends List<List<@Nullable String>[]>> {}
        void boundHoldsAnArray(Arr<?> a, Arr<? extends List<List<String>[]>> t) {
          // BUG: Diagnostic matches: BOUND_HOLDS_AN_ARRAY
          t = a;
        }
        static class Low<T extends List<? super String>> {}
        void boundHoldsALowerBound(Low<?> l, Low<? extends List<? super @Nullable String>> t) {
          // BUG: Diagnostic matches: BOUND_HOLDS_A_LOWER_BOUND
          t = l;
        }
        class Outer<E extends @Nullable Object> {
          class Inner {}
        }
        static class In<T extends Test.Outer<@Nullable String>.Inner> {}
        void boundHoldsAnInnerClass(In<?> i, In<? extends Test.Outer<String>.Inner> t) {
          // BUG: Diagnostic matches: BOUND_HOLDS_AN_INNER_CLASS
          t = i;
        }
        static class Reversed<B extends @Nullable Object, A extends @Nullable Object>
            extends HashMap<A, B> {}
        static class Coll<U extends Map<String, @Nullable String>> {}
        static class SubColl<T extends Reversed<@Nullable String, String>> extends Coll<T> {}
        static void takeCollection(Coll<? extends Map<String, String>> c) {}
        void boundIsASubclassOfTheComparedClass(SubColl<?> s) {
          // BUG: Diagnostic matches: BOUND_IS_A_SUBCLASS_OF_THE_COMPARED_CLASS
          takeCollection(s);
        }
        static class Wide<U extends List<? extends @Nullable Object>> {}
        static class Narrow<T extends List<String>> extends Wide<T> {}
        static void takeWide(Wide<? extends List<? extends Object>> w) {}
        void subclassBoundStatesATypeArgument(Narrow<?> n) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_STATES_A_TYPE_ARGUMENT
          takeWide(n);
        }
        void subclassBoundIsNullable(Sub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_IS_NULLABLE
          takeNonNull(s);
        }
        static class NullableListSub<T extends @Nullable List<String>> extends Base<T> {}
        static class NullableListSubSub<T extends @Nullable List<String>> extends NullableListSub<T> {}
        void subclassBoundIsASubtypeWithTheSameNullness(NullableListSub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_IS_A_SUBTYPE_WITH_THE_SAME_NULLNESS
          takeNonNull(s);
        }
        void subclassTwoLevelsDownBoundIsASubtypeWithTheSameNullness(NullableListSubSub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_TWO_LEVELS_DOWN_BOUND_IS_A_SUBTYPE_WITH_THE_SAME_NULLNESS
          takeNonNull(s);
        }
        void superBoundedInASubclassWhoseBoundIsASubtype(NullableListSub<? super ArrayList<String>> s) {
          // BUG: Diagnostic matches: SUPER_BOUNDED_IN_A_SUBCLASS_WHOSE_BOUND_IS_A_SUBTYPE
          takeNonNull(s);
        }
        static class InnerOuter {
          class Inner {}
        }
        static class SubInnerOfOuter extends InnerOuter.Inner {
          SubInnerOfOuter(InnerOuter o) {
            o.super();
          }
        }
        static class InnerBase<T extends InnerOuter.@Nullable Inner> {}
        static class InnerSub<T extends @Nullable SubInnerOfOuter> extends InnerBase<T> {}
        static void takeInnerBase(InnerBase<? extends InnerOuter.Inner> b) {}
        void subclassBoundIsASubclassOfAnInnerClassBound(InnerSub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_IS_A_SUBCLASS_OF_AN_INNER_CLASS_BOUND
          takeInnerBase(s);
        }
        static class MapBase<M extends @Nullable Map<@Nullable String, String>> {}
        static class MapSub<M extends @Nullable Map<String, String>> extends MapBase<M> {}
        static void takeMapBase(MapBase<? extends Object> b) {}
        void subclassBoundDiffersInANestedAnnotation(MapSub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_DIFFERS_IN_A_NESTED_ANNOTATION
          takeMapBase(s);
        }
        static class Enclosing<X extends @Nullable Object> {
          class Nested<Y> {}
        }
        static class TopNested extends Enclosing<@Nullable String>.Nested<String> {
          TopNested(Enclosing<@Nullable String> e) {
            e.super();
          }
        }
        static class Holder<T extends Enclosing<@Nullable String>.Nested<String>> {}
        static class TopSub<U extends TopNested> extends Holder<U> {}
        void subclassBoundHasNoEnclosingType(TopSub<?> s) {
          // BUG: Diagnostic matches: SUBCLASS_BOUND_IS_A_SUBCLASS_OF_THE_COMPARED_BOUND
          Holder<? extends Enclosing<String>.Nested<String>> h = s;
        }
        """);
  }

  @Test
  public void aBoundSubstitutesOnlyTheTypeArgumentsThatAreNotWildcards() {
    assertMessages(
        Map.of(
            "DEPENDS_ON_A_WILDCARD",
            """
            incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
                source: Dep<?, ?>
                               ^ implicit upper bound: List<A> (from B of Dep)
                target: Dep<?, ? extends List<? extends Object>>
                                                        ^^^^^^
                path: type argument for B of Dep -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
                note: A is the first type argument of Dep.
            """,
            "DEPENDS_ON_ITSELF",
            """
            incompatible nullability in wildcard upper bound for T of Self: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
                source: Self<?>
                             ^ implicit upper bound: @Nullable Comparable<T> (from T of Self)
                target: Self<? extends Comparable<?>>
                                       ^^^^^^^^^^^^^
            """,
            "DEPENDS_ON_A_WILDCARD_AND_A_STATED_ARGUMENT",
            """
            incompatible nullability in nested wildcard upper bound for K of Map: source has @Nullable Object where target requires Object
                source: Tri<?, String, ?>
                                       ^ implicit upper bound: Map<A, String> (from B of Tri)
                target: Tri<?, String, ? extends Map<? extends Object, String>>
                                                               ^^^^^^
                path: type argument for B of Tri -> upper bound of wildcard -> type argument for K of Map -> upper bound of wildcard
                note: A is the first type argument of Tri.
            """,
            "DEPENDS_ON_A_STATED_ARGUMENT",
            """
            incompatible nullability in nested type argument for E of List: source has @Nullable String where target requires String
                source: Dep<@Nullable String, ?>
                                              ^ implicit upper bound: List<@Nullable String> (from B of Dep)
                target: Dep<@Nullable String, ? extends List<String>>
                                                             ^^^^^^
                path: type argument for B of Dep -> upper bound of wildcard -> type argument for E of List
            """),
        """
        static class Dep<A extends @Nullable Object, B extends List<A>> {}
        static class Self<T extends @Nullable Comparable<T>> {}
        static class Tri<A extends @Nullable Object, C, B extends Map<A, C>> {}
        static void takeDep(Dep<?, ? extends List<? extends Object>> d) {}
        static void takeSelf(Self<? extends Comparable<?>> s) {}
        static void takeTri(Tri<?, String, ? extends Map<? extends Object, String>> t) {}
        static void takeStatedDep(Dep<@Nullable String, ? extends List<String>> d) {}
        void dependsOnAWildcard(Dep<?, ?> d) {
          // BUG: Diagnostic matches: DEPENDS_ON_A_WILDCARD
          takeDep(d);
        }
        void dependsOnItself(Self<?> s) {
          // BUG: Diagnostic matches: DEPENDS_ON_ITSELF
          takeSelf(s);
        }
        void dependsOnAWildcardAndAStatedArgument(Tri<?, String, ?> t) {
          // BUG: Diagnostic matches: DEPENDS_ON_A_WILDCARD_AND_A_STATED_ARGUMENT
          takeTri(t);
        }
        void dependsOnAStatedArgument(Dep<@Nullable String, ?> d) {
          // BUG: Diagnostic matches: DEPENDS_ON_A_STATED_ARGUMENT
          takeStatedDep(d);
        }
        """);
  }

  @Test
  public void aWildcardInAnEnclosingTypeArgumentShowsItsBound() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for T of Outer: source has @Nullable Object where target requires Object
            source: Outer<?>.Inner
                          ^ implicit upper bound: @Nullable Object (from T of Outer)
            target: Outer<? extends Object>.Inner
                                    ^^^^^^
        """,
        """
        static class Outer<T extends @Nullable Object> {
          class Inner {}
        }
        static void take(Outer<? extends Object>.Inner inner) {}
        void test(Outer<?>.Inner inner) {
          // BUG: Diagnostic matches: MESSAGE
          take(inner);
        }
        """);
  }

  @Test
  public void capturesDoNotAttributeNullnessToAContradictoryProjection() {
    assertNoBoundAttribution(
        """
        static class Box<A extends @Nullable Object, B extends @NonNull A> {}
        static Box<@Nullable String, ?> make() { throw new Error(); }
        static void take(Box<@Nullable String, ? extends String> x) {}
        void written(Box<@Nullable String, ?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          take(x);
        }
        void captured() {
          // BUG: Diagnostic matches: NO_BOUND
          take(make());
        }
        static class Nested<A extends @Nullable Object, B extends @Nullable List<@NonNull A>> {}
        static Nested<@Nullable String, ?> factory() { throw new Error(); }
        static void nested(Nested<@Nullable String, ? extends List<String>> x) {}
        void nestedCapture() {
          // BUG: Diagnostic matches: NO_BOUND
          nested(factory());
        }
        """);
  }

  @Test
  public void substitutedCapturesStayOutOfLabelsAndNotes() {
    makeHelper()
        .expectErrorMessage(
            "HIDDEN",
            message ->
                message.contains("incompatible nullability")
                    && checkNotes(message).isEmpty()
                    && !message.contains("implicit upper bound:")
                    && !message.contains("note:"))
        .expectErrorMessage(
            "CONCRETE",
            message ->
                message.contains(
                    "implicit upper bound: @Nullable List<ArrayList<String>> (from B of Box)"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Box<A, B extends @Nullable List<A>> {}
                static <A> List<Box<A, ?>> pair(A a) { throw new Error(); }
                static <A> List<Box<A, ? super ArrayList<A>>> lower(A a) { throw new Error(); }
                static <A> Map<@Nullable String, Box<A, ?>> map(A a) { throw new Error(); }
                static void take(List<? extends Box<?, ? extends List<?>>> xs) {}
                static void takeMap(Map<String, ? extends Box<?, ? extends List<?>>> xs) {}
                void bare(List<?> xs) {
                  // BUG: Diagnostic matches: HIDDEN
                  take(pair(xs));
                }
                void lowerBound(List<?> xs) {
                  // BUG: Diagnostic matches: HIDDEN
                  take(lower(xs));
                }
                void numbered(List<?> xs) {
                  // BUG: Diagnostic matches: HIDDEN
                  takeMap(map(xs));
                }
                void concrete() {
                  // BUG: Diagnostic matches: CONCRETE
                  take(pair(new ArrayList<String>()));
                }
                """))
        .doTest();
  }

  @Test
  public void aliasedCapturesKeepTheirDeclarationPositions() {
    makeHelper()
        .expectErrorMessage(
            "LIST",
            message -> message.contains("for C of Alt, whose upper bound is @Nullable List<B>."))
        .expectErrorMessage(
            "MAP",
            message ->
                message.contains("for C of Triple, whose upper bound is @Nullable Map<B, A>."))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Alt<A, B, C extends @Nullable List<B>> {}
                interface Triple<A, B, C extends @Nullable Map<B, A>> {}
                interface Input<T> {
                  Alt<T, T, ?> same();
                  Triple<T, T, ?> repeat();
                }
                void take(Alt<?, ?, ? extends List<?>> value) {}
                void takeMap(Triple<?, ?, ? extends Map<?, ?>> value) {}
                void same(Input<?> xs) {
                  // BUG: Diagnostic matches: LIST
                  take(xs.same());
                }
                void repeat(Input<?> xs) {
                  // BUG: Diagnostic matches: MAP
                  takeMap(xs.repeat());
                }
                """))
        .doTest();
  }

  @Test
  public void anExplicitNullableParentBoundIsIndependentOfTheUnannotatedDefault() {
    assertMessage(
        """
        incompatible nullability in wildcard upper bound for T of Parent: source has @Nullable Object where target requires Object
            source: Child<?>
                          ^ implicit upper bound: @Nullable Object (from U of Child)
            target: Parent<? extends Object>
                                     ^^^^^^
        """,
        """
        @NullUnmarked static class Parent<T extends @Nullable Object> {}
        @NullUnmarked static class Child<U> extends Parent<U> {}
        void explicitParent(Child<?> x) {
          // BUG: Diagnostic matches: MESSAGE
          Parent<? extends Object> y = x;
        }
        """);
  }

  /** Requires each marked conversion to fail without a bound label or note. */
  private void assertNoBoundAttribution(String members) {
    makeHelper()
        .expectErrorMessage(
            "NO_BOUND",
            message ->
                message.contains("incompatible nullability")
                    && !message.contains("implicit upper bound:")
                    && !message.contains("note:"))
        .addSourceLines("Test.java", nullMarkedClass(members))
        .doTest();
  }

  @Test
  public void aProjectionStillMattersWhenTheArgumentIsNonNull() {
    assertNoBoundAttribution(
        """
        class Parent<X extends @Nullable Object, V extends @Nullable List<X>> {}
        class Sub<T extends @Nullable Object, W extends @Nullable List<@NonNull T>> extends Parent<T,W> {}
        void convert(Sub<String, ?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<String, ? extends Object> y = x;
        }
        """);
  }

  @Test
  public void aRawBoundDiffersFromAParameterizedBound() {
    assertNoBoundAttribution(
        """
        class Parent<X extends @Nullable List> {}
        class Sub<W extends @Nullable List<?>> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Object> y = x;
        }
        """);
  }

  @Test
  public void aRawLowerConstraintDiffersFromAParameterizedConstraint() {
    assertNoBoundAttribution(
        """
        static class Parent<X extends @Nullable List<? super List<?>>> {}
        static class Sub<W extends @Nullable List<? super List>> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Object> y = x;
        }
        """);
  }

  @Test
  public void anExplicitExtendsConstraintDiffersFromAnUnboundedWildcard() {
    assertNoBoundAttribution(
        """
        class Parent<X extends @Nullable List<?>> {}
        class Sub<W extends @Nullable List<? extends Object>> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Object> y = x;
        }
        """);
  }

  @Test
  public void aWildcardConstraintRetainsNestedNullness() {
    assertNoBoundAttribution(
        """
        class Parent<X extends @Nullable List<? extends @Nullable String>> {}
        class Sub<W extends @Nullable List<? extends String>> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Object> y = x;
        }
        """);
  }

  @Test
  public void aRefinedIntersectionComponentChangesTheBound() {
    assertNoBoundAttribution(
        """
        interface Pair<T extends @Nullable Object> {}
        interface Marker {}
        interface Marker2 extends Marker {}
        class Parent<X extends Pair<@Nullable String> & Marker> {}
        class Sub<W extends Pair<@Nullable String> & Marker2> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Pair<String>> y = x;
        }
        """);
  }

  @Test
  public void aSingleInterfaceCannotNameAnIntersection() {
    assertNoBoundAttribution(
        """
        interface Pair<T extends @Nullable Object> {}
        interface Marker {}
        interface Both extends Pair<@Nullable String>, Marker {}
        class Parent<X extends Pair<@Nullable String> & Marker> {}
        class Sub<W extends Both> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Pair<String>> y = x;
        }
        """);
  }

  @Test
  public void anExtraInterfaceCannotNameASingleBound() {
    assertNoBoundAttribution(
        """
        interface Pair<T extends @Nullable Object> {}
        interface Marker {}
        class Parent<X extends Pair<@Nullable String>> {}
        class Sub<W extends Pair<@Nullable String> & Marker> extends Parent<W> {}
        void convert(Sub<?> x) {
          // BUG: Diagnostic matches: NO_BOUND
          Parent<? extends Pair<String>> y = x;
        }
        """);
  }

  @Test
  public void aSharedTargetCaretExplainsBothComparedBounds() {
    makeHelper()
        .expectErrorMessage(
            "BOTH",
            message ->
                message.contains("and 1 other differing position:")
                    && message.contains(
                        "for the marked ? in the target, NullAway uses the upper bound"
                            + " @Nullable Object.")
                    && message.contains(
                        "for the marked ? in the target, NullAway uses the upper bound"
                            + " List<@Nullable String>.")
                    && message.contains("reason: the target's ? super bound Same<?>"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A extends @Nullable Object, B extends List<@Nullable String>> {}
                interface Same<T extends ArrayList<@Nullable String>> extends Pair<T, T> {}
                void shared(List<? super Pair<? extends Object, ? extends Iterable<String>>> source) {
                  // BUG: Diagnostic matches: BOTH
                  List<? super Same<?>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void aDifferentRecursiveTargetBoundCannotNameTheComparedCapture() {
    assertNoBoundAttribution(
        """
        interface Parent<T extends @Nullable Comparable<T>> {}
        interface Child<U extends Comparable<U>> extends Parent<U> {}
        void reversed(List<? super Parent<? extends Comparable<?>>> source) {
          // BUG: Diagnostic matches: NO_BOUND
          List<? super Child<?>> target = source;
        }
        """);
  }

  @Test
  public void theSourceSupertypeKeepsItsNestedWildcardDeclaration() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for T of Parent: source has @Nullable Comparable<capture of ?> where target requires Comparable<?>
            source:           Hidden
            source supertype: Base<Child<?>>
                                         ^ implicit upper bound: @Nullable Comparable<U> (from U of Child)
            target:           Base<? extends Parent<? extends Comparable<?>>>
                                                              ^^^^^^^^^^^^^
        """,
        """
        interface Parent<T extends @Nullable Comparable<T>> {}
        interface Base<B> {}
        interface Child<U extends @Nullable Comparable<U>> extends Parent<U> {}
        interface Hidden extends Base<Child<?>> {}
        void test(Hidden source) {
          // BUG: Diagnostic matches: MESSAGE
          Base<? extends Parent<? extends Comparable<?>>> target = source;
        }
        """);
  }

  @Test
  public void aWildcardKeepsTheDeclarationAlongTheComparedPath() {
    makeHelper()
        .expectErrorMessage(
            "NESTED",
            message ->
                message.contains(
                    "implicit upper bound: @Nullable Comparable<U> (from U of Wrapper)"))
        .expectErrorMessage(
            "REVERSED",
            message ->
                message.contains(
                    "implicit upper bound: @Nullable Comparable<U> (from U of Wrapper)\n"))
        .expectErrorMessage(
            "ENCLOSING",
            message ->
                message.contains("implicit upper bound: @Nullable Comparable<U> (from U of Outer)"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Parent<T extends @Nullable Comparable<T>> {}
                interface Base<B> {}
                interface Wrapper<U extends @Nullable Comparable<U>> extends Base<Parent<U>> {}
                class Outer<U extends @Nullable Comparable<U>> {
                  abstract class Child implements Parent<U> {}
                }
                void nested(Wrapper<?> source) {
                  // BUG: Diagnostic matches: NESTED
                  Base<? extends Parent<? extends Comparable<?>>> target = source;
                }
                void reversed(List<? super Base<? extends Parent<? extends Comparable<?>>>> source) {
                  // BUG: Diagnostic matches: REVERSED
                  List<? super Wrapper<?>> target = source;
                }
                void enclosing(Outer<?>.Child source) {
                  // BUG: Diagnostic matches: ENCLOSING
                  Parent<? extends Comparable<?>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void anUnrelatedDirectSupertypeCannotSupplyANestedBound() {
    assertNoBoundAttribution(
        """
        interface Parent<A, B extends @Nullable List<? extends A>> {}
        interface Base<V> {}
        interface Wrapper<X, Y extends X, U extends @Nullable List<? extends Y>>
            extends Parent<Y, U>, Base<Parent<X, U>> {}
        void nested(Wrapper<?, ?, ?> source) {
          // BUG: Diagnostic matches: NO_BOUND
          Base<? extends Parent<?, ? extends List<?>>> target = source;
        }
        void reversed(List<? super Base<? extends Parent<?, ? extends List<?>>>> source) {
          // BUG: Diagnostic matches: NO_BOUND
          List<? super Wrapper<?, ?, ?>> target = source;
        }
        """);
  }

  @Test
  public void inheritedCapturesNameTheFormalsOfThePrintedClass() {
    makeHelper()
        .expectErrorMessage(
            "SOURCE_SELF",
            message ->
                message.contains("implicit upper bound: @Nullable Comparable<U> (from U of Child)"))
        .expectErrorMessage(
            "TARGET_SELF",
            message ->
                message.contains(
                    "implicit upper bound: @Nullable Comparable<U> (from U of Child)\n"))
        .expectErrorMessage(
            "SOURCE_SIBLING",
            message -> message.contains("implicit upper bound: @Nullable List<X> (from Y of Sub)"))
        .expectErrorMessage(
            "TARGET_SIBLING",
            message ->
                message.contains("implicit upper bound: @Nullable List<X> (from Y of Sub)\n"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Parent<T extends @Nullable Comparable<T>> {}
                interface Child<U extends @Nullable Comparable<U>> extends Parent<U> {}
                interface Box<A, B extends @Nullable List<A>> {}
                interface Sub<Y extends @Nullable List<X>, X> extends Box<X, Y> {}
                void self(Child<?> source) {
                  // BUG: Diagnostic matches: SOURCE_SELF
                  Parent<? extends Comparable<?>> target = source;
                }
                void reversedSelf(List<? super Parent<? extends Comparable<?>>> source) {
                  // BUG: Diagnostic matches: TARGET_SELF
                  List<? super Child<?>> target = source;
                }
                void sibling(Sub<?, ?> source) {
                  // BUG: Diagnostic matches: SOURCE_SIBLING
                  Box<?, ? extends List<?>> target = source;
                }
                void reversedSibling(List<? super Box<?, ? extends List<?>>> source) {
                  // BUG: Diagnostic matches: TARGET_SIBLING
                  List<? super Sub<?, ?>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void reversedComparisonNamesTheTargetCaptureByItsFormal() {
    makeHelper()
        .expectErrorMessage(
            "SELF",
            message ->
                message.contains("implicit upper bound: @Nullable Pair<T, T>")
                    && message.contains("reason: the target's ? super bound Shared<?>"))
        .expectErrorMessage(
            "DEPENDENT",
            message ->
                message.contains("implicit upper bound: @Nullable List<A>")
                    && message.contains("reason: the target's ? super bound Box<?, ?>"))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B> {}
                interface Shared<T extends @Nullable Pair<T, T>> {}
                interface Box<A, B extends @Nullable List<A>> {}
                void recursive(List<? super Shared<? extends Pair<?, ?>>> source) {
                  // BUG: Diagnostic matches: SELF
                  List<? super Shared<?>> target = source;
                }
                void dependent(Map<String, List<? super Box<?, ? extends List<?>>>> source) {
                  // BUG: Diagnostic matches: DEPENDENT
                  Map<String, List<? super Box<?, ?>>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void aSharedSupertypeCaretExplainsTheSourceBoundOnce() {
    makeHelper()
        .expectErrorMessage(
            "VIEW",
            message ->
                message.contains("source supertype: Base<Foo<?>>")
                    && message.contains("and 1 other differing position:")
                    && message
                            .lines()
                            .filter(line ->
                                line.contains(
                                    "note: the marked ? in the source supertype has implicit"
                                        + " upper bound"))
                            .count()
                        == 1)
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                static class Foo<T extends Map<@Nullable String, @Nullable String>> {}
                static class Base<X> {}
                static class Hidden extends Base<Foo<?>> {}
                void supertype(Hidden source) {
                  // BUG: Diagnostic matches: VIEW
                  Base<? extends Foo<? extends Map<String, String>>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void aNumberedTargetNoteNamesTheCapturedParameter() {
    makeHelper()
        .expectErrorMessage(
            "NUMBERED",
            message ->
                message.contains("and 1 other differing position:")
                    && message.contains(
                        "the marked ? in the target has implicit upper bound Pair<X, String>"
                            + " (from T of Box).")
                    && message.contains("note: X is the first type argument of Box."))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B extends @Nullable Object> {}
                interface Box<X, T extends Pair<X, String>> {}
                void numbered(Map<@Nullable String, Box<Integer, Pair<Integer, @Nullable String>>> source) {
                  // BUG: Diagnostic matches: NUMBERED
                  Map<String, ? extends Box<?, ?>> target = source;
                }
                """))
        .doTest();
  }

  @Test
  public void onlyTheRejectionAtTheSharedBoundExplainsTheUnannotatedDefault() {
    makeHelper()
        .expectErrorMessage("NESTED_FIRST", message -> explainsDefaultAt(message, 2))
        .expectErrorMessage("BOUND_FIRST", message -> explainsDefaultAt(message, 1))
        .addSourceLines(
            "Test.java",
            nullMarkedClass(
                """
                interface Pair<A, B> {}
                interface Dup<X> extends Pair<X, X> {}
                @NullUnmarked interface Legacy<T extends List<@Nullable String>> {}
                void nestedFirst(Dup<Legacy<?>> x) {
                  // BUG: Diagnostic matches: NESTED_FIRST
                  Pair<? extends Legacy<? extends @Nullable List<String>>, ? extends Legacy<? extends Object>> y = x;
                }
                void boundFirst(Dup<Legacy<?>> x) {
                  // BUG: Diagnostic matches: BOUND_FIRST
                  Pair<? extends Legacy<? extends Object>, ? extends Legacy<? extends @Nullable List<String>>> y = x;
                }
                Pair<? extends Legacy<? extends @Nullable List<String>>, ? extends Legacy<? extends Object>>
                    returnNestedFirst(Dup<Legacy<?>> x) {
                  // BUG: Diagnostic matches: NESTED_FIRST
                  return x;
                }
                """))
        .doTest();
  }

  /** Checks that the default explanation occurs once, in the entry for the bound itself. */
  private static boolean explainsDefaultAt(String message, int entry) {
    String explanation = "the bound is @Nullable because Legacy is unannotated";
    int note = message.indexOf(explanation);
    int first = message.indexOf("1. path:");
    int second = message.indexOf("2. path:");
    return first >= 0
        && second > first
        && note > first
        && note == message.lastIndexOf(explanation)
        && (note < second ? 1 : 2) == entry;
  }

  @Test
  public void aTargetBoundComparedThroughAnEnclosingTypeIsNotClaimedForItsWildcard() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for T of Base: source has Object where target requires a supertype of @Nullable Object
            source: List<? super Base<? extends Object>>
                                                ^^^^^^
            target: List<? super Outer<?>.Sub>
                                       ^
            path: type argument for E of List -> lower bound of wildcard -> type argument for T of Base -> upper bound of wildcard
            note: for the marked ? in the target, NullAway uses the upper bound @Nullable Object.
            reason: the target's ? super bound Outer<?>.Sub must be a subtype of Base<? extends Object>.
        """,
        """
        static class Base<T extends @Nullable Object> {}
        static class Outer<U extends String> {
          class Sub extends Base<U> {}
        }
        void test(List<? super Base<? extends Object>> s) {
          // BUG: Diagnostic matches: MESSAGE
          List<? super Outer<?>.Sub> t = s;
        }
        """);
  }

  @Test
  public void aTargetBoundComparedThroughAnInnerClassIsNotClaimedForAnOuterSupertype() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for P of Parent: source has Object where target requires a supertype of @Nullable Object
            source: List<? super Base<? extends Parent<? extends Object>>>
                                                                 ^^^^^^
            target: List<? super Outer<?>.Child>
                                       ^
            path: type argument for E of List -> lower bound of wildcard -> type argument for T of Base -> type argument for P of Parent -> upper bound of wildcard
            note: for the marked ? in the target, NullAway uses the upper bound @Nullable Object.
            reason: the target's ? super bound Outer<?>.Child must be a subtype of Base<? extends Parent<? extends Object>>.
        """,
        """
        interface Base<T extends @Nullable Object> {}
        interface Parent<P extends @Nullable Object> {}
        static class Outer<U extends String> implements Parent<Integer> {
          class Child implements Base<Parent<U>> {}
        }
        void test(List<? super Base<? extends Parent<? extends Object>>> s) {
          // BUG: Diagnostic matches: MESSAGE
          List<? super Outer<?>.Child> t = s;
        }
        """);
  }

  @Test
  public void aFormalPastTheTenthIsNamedByItsNumber() {
    assertMessage(
        """
        incompatible nullability in nested type argument for B of Pair: source has @Nullable String where target requires String
            source: Wide<Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Pair<Integer, @Nullable String>>
                                                                                                                                                   ^^^^^^^^^^^^^^^^
            target: Wide<?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?>
                                                             ^ implicit upper bound: Pair<A12, String> (from T of Wide)
            path: type argument for T of Wide -> upper bound of wildcard -> type argument for B of Pair
            note: A12 is type argument 12 of Wide.
        """,
        """
        interface Pair<A, B extends @Nullable Object> {}
        interface Wide<A1, A2, A3, A4, A5, A6, A7, A8, A9, A10, A11, A12, T extends Pair<A12, String>> {}
        void take(Wide<?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?> target) {}
        void test(
            Wide<Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer, Integer,
                Integer, Integer, Integer, Pair<Integer, @Nullable String>> source) {
          // BUG: Diagnostic matches: MESSAGE
          take(source);
        }
        """);
  }
}
