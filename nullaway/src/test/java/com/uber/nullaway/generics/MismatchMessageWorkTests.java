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

import static com.google.common.truth.Truth.assertWithMessage;

import com.google.errorprone.CompilationTestHelper;
import com.sun.management.ThreadMXBean;
import com.uber.nullaway.NullAway;
import java.lang.management.ManagementFactory;
import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.Assume;
import org.junit.Test;

/**
 * Building a generic nullability mismatch message reruns the check over both types, so it is
 * skipped for a mismatch whose error is suppressed, and each path it follows links to the path it
 * extends rather than copying it.
 */
public class MismatchMessageWorkTests {

  /** Makes the measured path escape so the JVM keeps its allocations. */
  private volatile TypePath measuredPath = TypePath.root();

  @Test
  public void aMismatchInAnExcludedNestedClassBuildsNoMessage() {
    AtomicInteger builds = new AtomicInteger();
    NullabilityMismatchMessage.buildListener = builds::incrementAndGet;
    try {
      CompilationTestHelper.newInstance(NullAway.class, getClass())
          .setArgs(
              JSpecifyJavacConfig.withJSpecifyModeArgs(
                  List.of(
                      "-XepOpt:NullAway:OnlyNullMarked=true",
                      "-XepOpt:NullAway:ExcludedClassAnnotations=Test.Excluded")))
          .addSourceLines(
              "Test.java",
              """
              import java.util.Collection;
              import java.util.List;
              import org.jspecify.annotations.NullMarked;
              @NullMarked
              class Test {
                @interface Excluded {}
                static void take(Collection<? extends Object> c) {}
                static List<?> make() {
                  throw new RuntimeException();
                }
                @Excluded
                static class Inner {
                  void assignment() {
                    List<?> l = make();
                    Collection<? extends Object> c = l;
                  }
                  void argument() {
                    take(make());
                  }
                  Collection<? extends Object> returned() {
                    return make();
                  }
                }
                void reported() {
                  // BUG: Diagnostic contains: incompatible nullability in wildcard upper bound for E of Collection
                  take(make());
                }
              }
              """)
          .doTest();
    } finally {
      NullabilityMismatchMessage.buildListener = null;
    }
    assertWithMessage(
            "NullAway checks an excluded nested class and drops its errors as suppressed, so only"
                + " the mismatch outside it builds a message")
        .that(builds.get())
        .isEqualTo(1);
  }

  @Test
  public void theWrittenAndViewedSourceReuseTheSameDeclaredView() {
    List<String> views = new ArrayList<>();
    NullabilityMismatches.declaredViewListener =
        (subtype, supertype) ->
            views.add(subtype.getSimpleName() + " as " + supertype.getSimpleName());
    try {
      CompilationTestHelper.newInstance(NullAway.class, getClass())
          .setArgs(
              JSpecifyJavacConfig.withJSpecifyModeArgs(
                  List.of("-XepOpt:NullAway:OnlyNullMarked=true")))
          .addSourceLines(
              "Test.java",
              """
              import org.jspecify.annotations.NullMarked;
              import org.jspecify.annotations.Nullable;
              @NullMarked
              class Test {
                interface Box<T> {}
                interface Base<T extends @Nullable Object> {}
                interface Alias extends Base<@Nullable String> {}
                interface Written extends Box<Alias> {}
                static void take(Box<? extends Base<String>> value) {}
                void test(Written value) {
                  // BUG: Diagnostic contains: incompatible nullability
                  take(value);
                }
              }
              """)
          .doTest();
    } finally {
      NullabilityMismatches.declaredViewListener = null;
    }
    assertWithMessage("declared supertype views computed for the mismatch")
        .that(views)
        .containsExactly("Written as Box", "Alias as Base");
  }

  @Test
  public void projectedWildcardsShareTheSourceParameterLookup() {
    AtomicInteger scans = new AtomicInteger();
    NullabilityMismatches.projectionListener = scans::incrementAndGet;
    try {
      CompilationTestHelper.newInstance(NullAway.class, getClass())
          .setArgs(
              JSpecifyJavacConfig.withJSpecifyModeArgs(
                  List.of("-XepOpt:NullAway:OnlyNullMarked=true")))
          .addSourceLines(
              "Test.java",
              """
              import java.util.List;
              import org.jspecify.annotations.NullMarked;
              import org.jspecify.annotations.Nullable;
              @NullMarked
              class Test {
                interface Base<X extends @Nullable Object, A extends List<X>, B extends List<X>> {}
                interface Sub<K extends @Nullable Object, A extends List<K>, B extends List<K>>
                    extends Base<K, A, B> {}
                void test(Sub<@Nullable String, ?, ?> s) {
                  // BUG: Diagnostic contains: and 2 other differing positions
                  Base<String, ?, ?> t = s;
                }
              }
              """)
          .doTest();
    } finally {
      NullabilityMismatches.projectionListener = null;
    }
    assertWithMessage("scans of the same Base declaration for A and B")
        .that(scans.get())
        .isEqualTo(1);
  }

  @Test
  public void eachDescentLinksToThePathItExtends() {
    TypePath path = TypePath.root();
    for (int i = 0; i < 50; i++) {
      TypePath next = path.then(TypePath.Step.typeArgument(i, null));
      assertWithMessage("parent of the path at depth %s", i + 1)
          .that(next.parent())
          .isSameInstanceAs(path);
      path = next;
    }
    assertWithMessage("type argument indices of the steps, root first")
        .that(path.steps().stream().map(TypePath.Step::index).toList())
        .containsExactlyElementsIn(IntStream.range(0, 50).boxed().toList())
        .inOrder();
  }

  @Test
  public void pathAllocationGrowsLinearlyWithDepth() {
    var threads = ManagementFactory.getThreadMXBean();
    Assume.assumeTrue(
        "The JVM exposes per-thread allocation statistics", threads instanceof ThreadMXBean);
    ThreadMXBean allocations = (ThreadMXBean) threads;
    Assume.assumeTrue(
        "The JVM measures allocations for the current thread",
        allocations.isThreadAllocatedMemorySupported()
            && allocations.getCurrentThreadAllocatedBytes() >= 0);

    int shallowDepth = 1024;
    int deepDepth = 4 * shallowDepth;
    allocatedBytes(allocations, deepDepth);
    long shallowBytes = allocatedBytes(allocations, shallowDepth);
    long deepBytes = allocatedBytes(allocations, deepDepth);
    assertWithMessage("bytes allocated by %s path descents", shallowDepth)
        .that(shallowBytes)
        .isGreaterThan(0);
    // Four times the depth costs about four times the allocation. Copying all prefixes costs
    // about sixteen times as much.
    assertWithMessage(
            "bytes allocated by %s path descents (%s descents allocated %s bytes)",
            deepDepth, shallowDepth, shallowBytes)
        .that(deepBytes)
        .isAtMost(6 * shallowBytes);
  }

  /** Counts bytes allocated while appending the same step to a path {@code depth} times. */
  private long allocatedBytes(ThreadMXBean allocations, int depth) {
    TypePath.Step step = TypePath.Step.arrayElement();
    TypePath path = TypePath.root();
    long start = allocations.getCurrentThreadAllocatedBytes();
    for (int i = 0; i < depth; i++) {
      path = path.then(step);
    }
    measuredPath = path;
    try {
      return allocations.getCurrentThreadAllocatedBytes() - start;
    } finally {
      Reference.reachabilityFence(measuredPath);
      measuredPath = TypePath.root();
    }
  }

  @Test
  public void repeatedTypesBuildOneKeyPerJavacObject() {
    var shapes = new IdentityHashMap<com.sun.tools.javac.code.Type, Integer>();
    RecordingGraph.shapeListener = type -> shapes.merge(type, 1, Integer::sum);
    try {
      compileMismatch(
          """
          interface Pair<A, B> {}
          interface Box<T> {}
          interface W<E extends @Nullable Object> {}
          static <X> void take(Box<? extends Pair<? extends X, ? extends X>> value) {}
          void test(Box<Pair<W<List<String>>, W<@Nullable List<String>>>> source) {
            // BUG: Diagnostic contains: incompatible nullability
            Test.<W<? extends List<String>>>take(source);
          }
          """);
    } finally {
      RecordingGraph.shapeListener = null;
    }
    assertWithMessage("key constructions per javac type")
        .that(shapes.values())
        .containsExactlyElementsIn(java.util.Collections.nCopies(shapes.size(), 1));
    assertWithMessage("types keyed during the diagnostic").that(shapes).isNotEmpty();
  }

  @Test
  public void failingConcretePairsAreComparedOncePerLevel() {
    assertSharedPairWork(
        "P<X, X>",
        """
        void assignment(L8<@Nullable String, ?> value) {
          // BUG: Diagnostic contains: incompatible nullability
          L8<String, ?> result = value;
        }
        """);
  }

  @Test
  public void repeatedArrayComponentsAreComparedOncePerLevel() {
    assertSharedPairWork(
        "P<X[], X[]>",
        """
        L8<String, ?> returned(L8<@Nullable String, ?> value) {
          // BUG: Diagnostic contains: incompatible nullability
          return value;
        }
        """);
  }

  @Test
  public void compatibleConcretePairsBesideAMismatchAreComparedOncePerLevel() {
    assertSharedPairWork(
        "P<X, X>",
        """
        void take(P<String, L8<String, ?>> target) {}
        void argument(P<@Nullable String, L8<String, ?>> value) {
          // BUG: Diagnostic contains: incompatible nullability
          take(value);
        }
        """);
  }

  /** Counts descents into the eight different instantiations of P in the implicit bounds. */
  private void assertSharedPairWork(String pair, String members) {
    StringBuilder source =
        new StringBuilder(
            """
            interface P<A extends @Nullable Object, B extends @Nullable Object> {}
            interface L0<X extends @Nullable Object, T> {}
            """);
    for (int i = 1; i <= 8; i++) {
      source.append(
          "interface L%d<X extends @Nullable Object, T extends L%d<%s, ?>> {}%n"
              .formatted(i, i - 1, pair));
    }
    AtomicInteger pairs = new AtomicInteger();
    RecordingGraph.concreteListener =
        type -> {
          if (type.tsym.getSimpleName().contentEquals("P")) {
            pairs.incrementAndGet();
          }
        };
    try {
      compileMismatch(source.append(members).toString());
    } finally {
      RecordingGraph.concreteListener = null;
    }
    assertWithMessage("comparisons of %s in eight shared bounds", pair)
        .that(pairs.get())
        .isEqualTo(8);
  }

  /**
   * Each Pi is the argument of one wildcard check, but both type arguments of P(i+1) reach that
   * check, so without sharing the checks against Pi double at every level.
   */
  @Test
  public void repeatedWildcardChecksOfDeclaredSupertypesRunOncePerLevel() {
    StringBuilder source =
        new StringBuilder(
            """
            interface Pair<A, B> {}
            interface Box<T> {}
            interface L0<T extends @Nullable Object> {}
            interface V0 extends L0<@Nullable String> {}
            """);
    for (int i = 1; i <= 8; i++) {
      String target = i == 1 ? "L0<? extends Object>" : "L" + (i - 1) + "<?>";
      source.append(
          """
          interface L%d<T extends Pair<? extends %s, ? extends %s>> {}
          interface P%d extends Pair<V%d, V%d> {}
          interface V%d extends L%d<P%d> {}
          """
              .formatted(i, target, target, i, i - 1, i - 1, i, i, i));
    }
    AtomicInteger checks = new AtomicInteger();
    RecordingGraph.wildcardListener =
        type -> {
          if (type.tsym.getSimpleName().toString().matches("P\\d+")) {
            checks.incrementAndGet();
          }
        };
    try {
      compileMismatch(
          source
              .append(
                  """
                  interface Written extends Box<V8> {}
                  static void take(Box<? extends L8<?>> b) {}
                  void test(Written source) {
                    // BUG: Diagnostic contains: incompatible nullability
                    take(source);
                  }
                  """)
              .toString());
    } finally {
      RecordingGraph.wildcardListener = null;
    }
    assertWithMessage("wildcard checks against P1 to P8").that(checks.get()).isEqualTo(8);
  }

  /** Compiles a generic conversion while the test measures diagnostic work. */
  private void compileMismatch(String members) {
    CompilationTestHelper.newInstance(NullAway.class, getClass())
        .setArgs(
            JSpecifyJavacConfig.withJSpecifyModeArgs(
                List.of("-XepOpt:NullAway:OnlyNullMarked=true")))
        .addSourceLines(
            "Test.java",
            """
            import java.util.*;
            import org.jspecify.annotations.*;
            @NullMarked class Test {
            %s}
            """
                .formatted(members))
        .doTest();
  }

  @Test
  public void aSharedCapturePairIsComparedOnlyOnce() {
    AtomicInteger comparisons = new AtomicInteger();
    NullabilityMismatchMessage.boundPairListener =
        (declared, compared) -> {
          if (compared instanceof com.sun.tools.javac.code.Type.CapturedType) {
            comparisons.incrementAndGet();
          }
        };
    try {
      compileMismatch(
          """
          interface Pair<A, B> {}
          static class Shared<T extends @Nullable Pair<T, T>> {}
          void shared(Shared<?> x) {
            // BUG: Diagnostic contains: incompatible nullability
            Shared<? extends Pair<?, ?>> y = x;
          }
          """);
    } finally {
      NullabilityMismatchMessage.boundPairListener = null;
    }
    assertWithMessage("comparisons of the capture in Pair<T, T>")
        .that(comparisons.get())
        .isEqualTo(1);
  }

  @Test
  public void repeatedProjectionsCheckTheVariableBoundOnce() {
    AtomicInteger projections = new AtomicInteger();
    NullabilityMismatchMessage.projectionListener = symbol -> projections.incrementAndGet();
    try {
      compileMismatch(
          """
          static class Base<A extends Object, T extends @Nullable Map<A, A>> {}
          static class Sub<A extends Object, U extends @Nullable Map<@NonNull A, @NonNull A>>
              extends Base<A, U> {}
          void projected(Sub<String, ?> x) {
            // BUG: Diagnostic contains: incompatible nullability
            Base<String, ? extends Map<String, String>> y = x;
          }
          """);
    } finally {
      NullabilityMismatchMessage.projectionListener = null;
    }
    assertWithMessage("nullness checks of A in both Map positions")
        .that(projections.get())
        .isEqualTo(1);
  }

  @Test
  public void resolvingCapturesScansEachProjectedArgumentOnce() {
    for (int width : List.of(16, 32, 64)) {
      checkProjectionWork(width, false);
      checkProjectionWork(width, true);
    }
  }

  /** Counts the arguments visited to name the captures in one implicit bound. */
  private void checkProjectionWork(int width, boolean nested) {
    String parameters =
        IntStream.range(0, width)
            .mapToObj(i -> "A" + i)
            .collect(java.util.stream.Collectors.joining(", "));
    String wildcards = "?, ".repeat(width - 1) + "?";
    String bound = "P<" + parameters + ">";
    String target = "P<" + wildcards + ">";
    if (nested) {
      bound = "List<" + bound + ">";
      target = "List<? extends " + target + ">";
    }
    AtomicInteger visits = new AtomicInteger();
    NullabilityMismatchMessage.argumentListener =
        holder -> {
          if (holder.tsym.getSimpleName().contentEquals("Base")) {
            visits.incrementAndGet();
          }
        };
    try {
      compileMismatch(
          """
          interface P<%1$s> {}
          interface Base<%1$s, T extends @Nullable %2$s> {}
          interface Sub<%1$s, T extends @Nullable %2$s> extends Base<%1$s, T> {}
          void test(Sub<%3$s, ?> s) {
            // BUG: Diagnostic contains: implicit upper bound: @Nullable %2$s (from T of Sub)
            Base<%3$s, ? extends %4$s> t = s;
          }
          """
              .formatted(parameters, bound, wildcards, target));
    } finally {
      NullabilityMismatchMessage.argumentListener = null;
    }
    assertWithMessage("Arguments visited for %s", bound).that(visits.get()).isEqualTo(width + 1);
  }
}
