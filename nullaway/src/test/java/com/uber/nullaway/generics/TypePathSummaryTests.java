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

import static com.google.common.truth.Truth.assertThat;

import org.junit.Test;

/** Checks paths for which the comparison recorder does not supply a named type parameter. */
public class TypePathSummaryTests {

  @Test
  public void theRootOmitsNoSteps() {
    assertThat(TypePath.root().summary()).isEqualTo(new TypePath.Summary("", false));
  }

  @Test
  public void aMissingFormalLeavesTheOneBasedArgumentNumber() {
    TypePath path = TypePath.root().then(TypePath.Step.typeArgument(2, null));
    assertThat(path.summary()).isEqualTo(new TypePath.Summary("type argument 3", false));
  }

  @Test
  public void aWildcardWithAMissingFormalNamesTheArgumentNumber() {
    TypePath path = TypePath.root().then(TypePath.Step.typeArgument(2, null));
    assertThat(path.then(TypePath.Step.wildcardUpperBound()).summary())
        .isEqualTo(new TypePath.Summary("wildcard upper bound for type argument 3", false));
  }

  @Test
  public void aBoundAtTheRootHasNoOwner() {
    assertThat(TypePath.root().then(TypePath.Step.wildcardUpperBound()).summary())
        .isEqualTo(new TypePath.Summary("wildcard upper bound", false));
  }

  @Test
  public void aBoundDoesNotBorrowAnArgumentAcrossAnArrayStep() {
    TypePath array =
        TypePath.root()
            .then(TypePath.Step.typeArgument(0, null))
            .then(TypePath.Step.arrayElement());
    assertThat(array.then(TypePath.Step.wildcardLowerBound()).summary())
        .isEqualTo(new TypePath.Summary("nested wildcard lower bound", true));
  }

  @Test
  public void anEnclosingTypeKeepsItsOwnName() {
    TypePath path =
        TypePath.root().then(TypePath.Step.arrayElement()).then(TypePath.Step.enclosingType());
    assertThat(path.summary()).isEqualTo(new TypePath.Summary("nested enclosing type", true));
  }
}
