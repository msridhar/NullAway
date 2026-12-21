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

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class TopLevelNullableTest {

  @Test
  public void aPrintedTypeIsNullableAtItsTopLevelOnlyWhereThePrinterPutsThatAnnotation() {
    Map<String, Boolean> expected =
        Map.ofEntries(
            Map.entry("@Nullable String", true),
            Map.entry("String", false),
            Map.entry("List<@Nullable String>", false),
            Map.entry("@Nullable List<String>", true),
            Map.entry("Outer.@Nullable Inner", true),
            Map.entry("Outer<String>.@Nullable Inner", true),
            Map.entry("Outer<String>.@Nullable Inner<List<String>>", true),
            Map.entry("Outer.@Nullable Middle.Inner", false),
            Map.entry("Outer<Map.@Nullable Entry>.Inner", false),
            Map.entry("String @Nullable []", true),
            Map.entry("String @Nullable [] []", false),
            Map.entry("@Nullable String []", false),
            Map.entry("Outer.@Nullable Inner []", false),
            Map.entry("@Nullable String @Nullable []", true));
    Map<String, Boolean> actual = new HashMap<>();
    for (String printed : expected.keySet()) {
      actual.put(printed, MismatchMessageTestBase.isTopLevelNullable(printed));
    }
    assertWithMessage("top-level nullness by printed type")
        .that(actual)
        .containsExactlyEntriesIn(expected);
  }
}
