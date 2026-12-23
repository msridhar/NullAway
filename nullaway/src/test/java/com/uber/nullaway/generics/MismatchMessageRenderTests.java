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

import com.google.common.base.Verify;
import com.google.errorprone.CompilationTestHelper;
import com.uber.nullaway.NullAway;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/** Counts marked type renders with and without a source supertype line. */
public class MismatchMessageRenderTests {

  @Test
  public void aMessageThatFailsToBuildFallsBackToOneLineWithTheFailure() {
    assertFallback(
        () -> {
          Verify.verify(false, "first\nsecond");
        },
        "com.google.common.base.VerifyException: first second at "
            + "com.uber.nullaway.generics.MismatchMessageRenderTests.");
  }

  @Test
  public void aJavacAssertionWhileBuildingTheMessageAlsoFallsBack() {
    assertFallback(
        () -> {
          throw new AssertionError("probe");
        },
        "java.lang.AssertionError: probe at com.uber.nullaway.generics.MismatchMessageRenderTests.");
  }

  @Test
  public void aFailureThrownOutsideNullAwayQuotesItsFirstFrame() {
    assertFallback(
        () -> {
          IllegalStateException e = new IllegalStateException("library");
          e.setStackTrace(
              new StackTraceElement[] {
                new StackTraceElement("java.util.Objects", "requireNonNull", "Objects.java", 233)
              });
          throw e;
        },
        "java.lang.IllegalStateException: library at java.util.Objects.requireNonNull(Objects.java:233))");
  }

  @Test
  public void aFailureWithoutAStackTraceQuotesOnlyItsMessage() {
    assertFallback(
        () -> {
          IllegalStateException e = new IllegalStateException("no trace");
          e.setStackTrace(new StackTraceElement[0]);
          throw e;
        },
        "java.lang.IllegalStateException: no trace)");
  }

  /**
   * Compiles one mismatch while building its message runs {@code failure}, and checks that the
   * error is reported on one line whose parenthesized quote of the failure starts with {@code
   * quoted}.
   */
  private void assertFallback(Runnable failure, String quoted) {
    String start =
        "incompatible types: List<@Nullable String> cannot be converted to List<String>. NullAway"
            + " could not build the detailed message ("
            + quoted;
    String end =
        "). Report this NullAway bug with the code that triggers it at"
            + " https://github.com/uber/NullAway/issues.";
    NullabilityMismatchMessage.buildListener = failure;
    try {
      CompilationTestHelper.newInstance(NullAway.class, getClass())
          .setArgs(
              JSpecifyJavacConfig.withJSpecifyModeArgs(
                  List.of("-XepOpt:NullAway:OnlyNullMarked=true")))
          .expectErrorMessage(
              "FALLBACK",
              message -> {
                String firstLine = message.lines().findFirst().orElse("");
                return firstLine.contains(start) && firstLine.endsWith(end);
              })
          .addSourceLines(
              "Test.java",
              """
              import java.util.List;
              import org.jspecify.annotations.NullMarked;
              import org.jspecify.annotations.Nullable;
              @NullMarked
              class Test {
                void test(List<@Nullable String> source) {
                  // BUG: Diagnostic matches: FALLBACK
                  List<String> target = source;
                }
              }
              """)
          .doTest();
    } finally {
      NullabilityMismatchMessage.buildListener = null;
    }
  }

  @Test
  public void rendersTheWrittenSourceOnceWithAView() {
    List<String> rendered =
        renderLabels(
            """
            static class Sub extends Base<List<@Nullable String>> {}
            void test(Sub s) {
              // BUG: Diagnostic contains: source supertype: Base<List<@Nullable String>>
              take(s);
            }
            """);
    assertWithMessage("marked type rows rendered for a source with a supertype view")
        .that(rendered)
        .containsExactly("source", "source supertype", "target");
  }

  @Test
  public void rendersTheWrittenSourceOnceWithoutAView() {
    List<String> rendered =
        renderLabels(
            """
            void test(Base<List<@Nullable String>> s) {
              // BUG: Diagnostic contains: source: Base<List<@Nullable String>>
              take(s);
            }
            """);
    assertWithMessage("marked type rows rendered for a source without a supertype view")
        .that(rendered)
        .containsExactly("source", "target");
  }

  /** Compiles one mismatch and returns the labels of its rendered type rows. */
  private List<String> renderLabels(String members) {
    List<String> labels = new ArrayList<>();
    NullabilityMismatchMessage.markedTypeListener = labels::add;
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
                static class Base<T extends @Nullable Object> {}
                static void take(Base<List<String>> b) {}
              """
                  + members
                  + "}")
          .doTest();
      return labels;
    } finally {
      NullabilityMismatchMessage.markedTypeListener = null;
    }
  }
}
