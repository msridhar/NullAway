package com.uber.nullaway.generics;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import com.google.errorprone.VisitorState;
import com.google.errorprone.suppliers.Supplier;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.file.JavacFileManager;
import com.sun.tools.javac.util.Context;
import org.junit.Test;

public class SyntheticAnnotationTests {

  @Test
  public void syntheticNullableIsScopedToItsCompilation() {
    checkAnnotation(GenericsChecks::getSyntheticNullableAnnotType, "nullaway.synthetic.Nullable");
  }

  @Test
  public void syntheticNonNullIsScopedToItsCompilation() {
    checkAnnotation(GenericsChecks::getSyntheticNonNullAnnotType, "nullaway.synthetic.NonNull");
  }

  /** Checks that interleaved lookups preserve the annotation created for each compiler context. */
  private static void checkAnnotation(Supplier<Type> annotation, String qualifiedName) {
    VisitorState first = newState();
    VisitorState second = newState();
    Type firstType = annotation.get(first);
    Type secondType = annotation.get(second);

    assertThat(secondType).isNotSameInstanceAs(firstType);
    assertThat(annotation.get(first)).isSameInstanceAs(firstType);
    assertThat(annotation.get(second)).isSameInstanceAs(secondType);
    assertThat(firstType.tsym.getQualifiedName().toString()).isEqualTo(qualifiedName);
    assertThat(secondType.tsym.getQualifiedName().toString()).isEqualTo(qualifiedName);
    assertWithMessage("Synthetic %s from the first context", qualifiedName)
        .that(GenericsChecks.isSyntheticNullnessAnnotation(firstType))
        .isTrue();
    assertWithMessage("Synthetic %s from the second context", qualifiedName)
        .that(GenericsChecks.isSyntheticNullnessAnnotation(secondType))
        .isTrue();

    Type sameName =
        new Type.ErrorType(
            firstType.tsym.name, (Symbol.TypeSymbol) firstType.tsym.owner, Type.noType);
    assertWithMessage("Unrelated annotation named %s", qualifiedName)
        .that(GenericsChecks.isSyntheticNullnessAnnotation(sameName))
        .isFalse();
  }

  /** Creates a visitor state backed by an independent compiler context. */
  private static VisitorState newState() {
    Context context = new Context();
    JavacFileManager.preRegister(context);
    return VisitorState.createForUtilityPurposes(context);
  }
}
