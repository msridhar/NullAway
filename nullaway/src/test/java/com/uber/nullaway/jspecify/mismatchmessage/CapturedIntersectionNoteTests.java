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

import org.junit.Test;

/** Checks when a note can render the upper bound of a captured wildcard with an intersection. */
public class CapturedIntersectionNoteTests extends MismatchMessageTestBase {

  @Test
  public void aPrintableIntersectionBoundGetsANote() {
    assertMessage(
        """
        incompatible nullability in type argument for E of Box: source has @Nullable String where target requires String
            source: capture of ?
                    ^^^^^^^^^^^^
            target: Box<String>
                        ^^^^^^
            note: capture of ? is a captured wildcard whose upper bound is Box<@Nullable String> & Marker.
        """,
        """
        interface Marker {}
        static class Box<E extends @Nullable Object> {}
        interface Holder<T extends @Nullable Box<@Nullable String> & @Nullable Marker> {
          @NonNull T value();
        }
        void test(Holder<?> holder) {
          // BUG: Diagnostic matches: MESSAGE
          Box<String> box = holder.value();
        }
        """);
  }

  @Test
  public void anIntersectionBoundWithAnUnresolvedCaptureGetsNoNote() {
    assertMessage(
        """
        incompatible nullability in nested wildcard upper bound for E of List: source has @Nullable Object where target requires Object
            source: capture of ?
                    ^^^^^^^^^^^^
            target: Box<? extends List<? extends Object>>
                                                 ^^^^^^
            path: type argument for E of Box -> upper bound of wildcard -> type argument for E of List -> upper bound of wildcard
        """,
        """
        interface Marker {}
        static class Box<E extends @Nullable Object> {}
        interface Holder<A extends @Nullable Object, T extends Box<List<? extends A>> & Marker> {
          @NonNull T value();
        }
        void test(Holder<?, ?> holder) {
          // BUG: Diagnostic matches: MESSAGE
          Box<? extends List<? extends Object>> box = holder.value();
        }
        """);
  }
}
