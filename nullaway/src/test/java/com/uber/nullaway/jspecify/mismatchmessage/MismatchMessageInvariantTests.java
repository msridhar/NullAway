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

import static com.google.common.truth.Truth.assertWithMessage;
import static com.uber.nullaway.jspecify.mismatchmessage.MismatchMessageTestBase.checkCarets;
import static com.uber.nullaway.jspecify.mismatchmessage.MismatchMessageTestBase.checkInvariants;
import static com.uber.nullaway.jspecify.mismatchmessage.MismatchMessageTestBase.checkNotes;
import static com.uber.nullaway.jspecify.mismatchmessage.MismatchMessageTestBase.checkUnannotatedClassWasCompared;

import org.junit.Test;

/** Checks that diagnostic fixtures reject misplaced marks and bound attributions. */
public class MismatchMessageInvariantTests {

  private static final String NUMBERED_MAP =
      """
      incompatible nullability in type argument for K of Map and 1 other differing position: source has @Nullable String where target requires String
          source: Map<@Nullable String, @Nullable String>
                      ^^^^^^^^^^^^^^^^  ^^^^^^^^^^^^^^^^
                      1                 2
          target: Map<String, String>
                      ^^^^^^  ^^^^^^
                      1       2

          1. path: type argument for K of Map
             source: @Nullable String
             target: String

          2. path: type argument for V of Map
             source: @Nullable String
             target: String
      """;

  private static final String NESTED_BOUND_PATH =
      "type argument for E of List -> upper bound of wildcard -> type argument for T of Legacy"
          + " -> upper bound of wildcard";

  private static final String LEGACY_NOTE =
      "note: the marked ? in the source has implicit upper bound @Nullable Object (from T of"
          + " Legacy); the bound is @Nullable because Legacy is unannotated.";

  @Test
  public void eachNumberCanMarkItsOwnCaret() {
    assertWithMessage("diagnostic with both target caret runs\n%s", NUMBERED_MAP)
        .that(checkCarets(NUMBERED_MAP))
        .isEmpty();
  }

  @Test
  public void numberedEntriesDoNotReplaceTheTargetTypeLine() {
    String missingTarget =
        NUMBERED_MAP.replace(
            """
                target: Map<String, String>
                            ^^^^^^  ^^^^^^
                            1       2
            """,
            "");
    assertWithMessage("diagnostic with only detail target lines\n%s", missingTarget)
        .that(checkCarets(missingTarget))
        .hasSize(1);
  }

  @Test
  public void aNumberedIntersectionStillNeedsATargetTypeLine() {
    String message =
        """
        incompatible nullability in type argument for T of A and 1 other differing position: source has @Nullable String where target requires String
            source: B
            target: A<String> & D<String>

            1. path: type argument for T of A
               source: @Nullable String
               target: String

            2. path: type argument for T of D
               source: @Nullable String
               target: String
        """;
    assertWithMessage("diagnostic with an unmarked intersection target\n%s", message)
        .that(checkCarets(message))
        .isEmpty();
    String missingTarget = message.replace("    target: A<String> & D<String>\n", "");
    assertWithMessage("diagnostic missing the intersection target\n%s", missingTarget)
        .that(checkCarets(missingTarget))
        .hasSize(1);
    String markedTarget =
        message.replace(
            "    target: A<String> & D<String>\n",
            "    target: A<String> & D<String>\n              ^^^^^^\n");
    assertWithMessage("diagnostic with a caret under the intersection target\n%s", markedTarget)
        .that(checkCarets(markedTarget))
        .hasSize(1);
  }

  @Test
  public void numbersAloneDoNotMarkTargetMismatches() {
    String unmarked = NUMBERED_MAP.replace("                ^^^^^^  ^^^^^^\n", "");
    assertWithMessage("diagnostic with no target caret row\n%s", unmarked)
        .that(checkCarets(unmarked))
        .hasSize(2);
  }

  @Test
  public void aMissingCaretLeavesItsEntryUnmarked() {
    String missingSecond =
        NUMBERED_MAP.replace("                ^^^^^^  ^^^^^^\n", "                ^^^^^^\n");
    assertWithMessage("diagnostic with one missing target caret run\n%s", missingSecond)
        .that(checkCarets(missingSecond))
        .hasSize(1);
  }

  @Test
  public void aNumberCannotUseACaretFromAnEarlierRow() {
    String message =
        """
        incompatible nullability in type argument for T of Box and 1 other differing position: source has @Nullable List<String> where target requires List<String>
            target: Box<List<String>>
                        ^^^^^^^^^^^^
                        1
                             ^^^^^^
                        2

            1. path: type argument for T of Box
            2. path: type argument for T of Box -> type argument for E of List
        """;
    assertWithMessage("second number aligns only with the first caret row\n%s", message)
        .that(checkCarets(message))
        .hasSize(1);
  }

  @Test
  public void numberedMarksCanShareOneCaret() {
    String message =
        """
        incompatible nullability in nested type argument for K of Map and 1 other differing position: source has @Nullable String where target requires String
            target: Box<?>
                        ^
                        1,2

            1. path: type argument for T of Box -> upper bound of wildcard -> type argument for K of Map
            2. path: type argument for T of Box -> upper bound of wildcard -> type argument for V of Map
        """;
    assertWithMessage("diagnostic with a shared target caret\n%s", message)
        .that(checkCarets(message))
        .isEmpty();
  }

  private static final String LEGACY_CARET =
      """
      incompatible nullability in wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
          source: Child<?>
                        ^ implicit upper bound: @Nullable Object (from U of Child)
          target: Legacy<? extends Object>
                                   ^^^^^^
          note: the bound is @Nullable because Legacy is unannotated
      """;

  private static final String TARGET_CARET =
      """
      incompatible nullability in nested wildcard upper bound for E of List: source has Object where target requires a supertype of @Nullable Object
          source: List<? super List<? extends Object>>
                                              ^^^^^^
          target: List<? super List<?>>
                                    ^ implicit upper bound: @Nullable Object (from E of List)
      """;

  @Test
  public void aSeparateNoteMustBlameTheComparedClassEvenWhenTheCaretNamesASubclass() {
    assertWithMessage("%s", LEGACY_CARET).that(checkInvariants(LEGACY_CARET)).isEmpty();
    String wrongClass = LEGACY_CARET.replace("because Legacy", "because Child");
    assertWithMessage("%s", wrongClass).that(checkInvariants(wrongClass)).hasSize(1);
  }

  @Test
  public void aCaretCannotHideAnUnannotatedClassAttributionInItsBound() {
    String message =
        """
        incompatible nullability
            source: Child<?>
                          ^ implicit upper bound: @Nullable Object (from U of Child); the bound is @Nullable because Other is unannotated
        """;
    assertWithMessage("%s", message).that(checkUnannotatedClassWasCompared(message)).hasSize(1);
  }

  @Test
  public void aSeparateNoteNeedsANullableSourceBound() {
    String nested =
        LEGACY_CARET.replace("bound: @Nullable Object", "bound: List<@Nullable Object>");
    assertWithMessage("%s", nested).that(checkUnannotatedClassWasCompared(nested)).hasSize(1);
  }

  @Test
  public void aSeparateNoteRequiresASourceBound() {
    String missing =
        LEGACY_CARET.replace(" implicit upper bound: @Nullable Object (from U of Child)", "");
    assertWithMessage("%s", missing).that(checkUnannotatedClassWasCompared(missing)).hasSize(1);
  }

  @Test
  public void theSourceCaretMustAgreeWithTheComparedNullness() {
    String wrong = LEGACY_CARET.replace("bound: @Nullable Object", "bound: Object");
    assertWithMessage("%s", wrong).that(checkNotes(wrong)).hasSize(1);
  }

  @Test
  public void theTargetCaretMustAgreeWithTheComparedNullnessInsideALowerBound() {
    assertWithMessage("%s", TARGET_CARET).that(checkInvariants(TARGET_CARET)).isEmpty();
    String wrong = TARGET_CARET.replace("bound: @Nullable Object", "bound: Object");
    assertWithMessage("%s", wrong).that(checkNotes(wrong)).hasSize(1);
  }

  @Test
  public void caretBoundsCannotPrintCapturesEvenWithoutAPathInTheSummary() {
    String message =
        """
        incompatible nullability
            source supertype: Base<?>
                                   ^ implicit upper bound: List<capture of ?> (from T of Base)
            target:           Base<?>
                                   ^ implicit upper bound: Map<String, capture of ?> (from T of Base)
        """;
    assertWithMessage("%s", message).that(checkNotes(message)).hasSize(2);
  }

  @Test
  public void aCaretOnAnExplicitBoundCannotDescribeAnImplicitOne() {
    String explicit = TARGET_CARET.replace("List<?>", "List<? extends Object>");
    assertWithMessage("%s", explicit).that(checkCarets(explicit)).hasSize(1);
  }

  @Test
  public void anUnrecognizedSummaryCannotSkipTheBoundChecks() {
    String message = TARGET_CARET.replace("source has", "source may be");
    assertWithMessage("%s", message).that(checkInvariants(message)).hasSize(1);
  }

  @Test
  public void aNestedSummaryChecksTheSourceBoundWithoutAPathLine() {
    String nested = LEGACY_CARET.replace("in wildcard", "in nested wildcard");
    assertWithMessage("%s", nested).that(checkInvariants(nested)).isEmpty();
    String wrong = nested.replace("bound: @Nullable Object", "bound: Object");
    assertWithMessage("%s", wrong).that(checkNotes(wrong)).hasSize(1);
  }

  @Test
  public void aHiddenInnerBoundCanDifferFromTheBoundOnTheCaret() {
    String message =
        """
        incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
            source: Wild<?>
                         ^ implicit upper bound: List<?> (from T of Wild)
            target: Wild<? extends List<? extends Object>>
                                              ^^^^^^
            path: type argument for T of Wild -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
        """;
    assertWithMessage("%s", message).that(checkInvariants(message)).isEmpty();
  }

  @Test
  public void aSinglePathStillChecksTheComparedTargetBound() {
    String message =
        TARGET_CARET
            + "    path: type argument for E of List -> lower bound of wildcard -> type argument for E of List -> upper bound of wildcard\n";
    String wrong = message.replace("bound: @Nullable Object", "bound: Object");
    assertWithMessage("%s", wrong).that(checkNotes(wrong)).hasSize(1);
  }

  @Test
  public void aSingleNoteMustBlameTheFinalWildcardHolder() {
    String message =
        """
        incompatible nullability in nested wildcard upper bound for T of Legacy: source has @Nullable Object where target requires Object
            path: %s
            %s
        """
            .formatted(NESTED_BOUND_PATH, LEGACY_NOTE);
    assertWithMessage("note naming the final wildcard holder\n%s", message)
        .that(checkUnannotatedClassWasCompared(message))
        .isEmpty();
    String earlierHolder = message.replace("because Legacy", "because List");
    assertWithMessage("note blaming the first wildcard holder\n%s", earlierHolder)
        .that(checkUnannotatedClassWasCompared(earlierHolder))
        .hasSize(1);
  }

  @Test
  public void aNumberedNoteMustBlameItsOwnFinalWildcardHolder() {
    String message =
        """
        incompatible nullability in type argument for K of Map and 1 other differing position: source has @Nullable String where target requires String

            1. path: type argument for K of Map
               source: @Nullable String
               target: String

            2. path: type argument for V of Map -> %s
               source: @Nullable Object
               target: Object
               %s
        """
            .formatted(NESTED_BOUND_PATH, LEGACY_NOTE);
    assertWithMessage("numbered note naming its final wildcard holder\n%s", message)
        .that(checkUnannotatedClassWasCompared(message))
        .isEmpty();
    String earlierHolder = message.replace("because Legacy", "because List");
    assertWithMessage("numbered note blaming an earlier wildcard holder\n%s", earlierHolder)
        .that(checkUnannotatedClassWasCompared(earlierHolder))
        .hasSize(1);
  }
}
