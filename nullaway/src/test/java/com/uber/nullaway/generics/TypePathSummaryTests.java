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
