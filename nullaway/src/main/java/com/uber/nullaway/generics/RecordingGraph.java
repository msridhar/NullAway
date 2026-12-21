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

import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Equivalence;
import com.sun.tools.javac.code.BoundKind;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * The comparisons one recording {@link CheckIdenticalNullabilityVisitor} has run, so that the
 * diagnostic runs each shared comparison once. Only a visitor created with a {@link
 * NullabilityMismatches} recorder creates one; an ordinary check never does.
 *
 * <p>Comparisons are shared by interned keys rather than by javac objects, because substitution and
 * capture conversion create new {@code Type} objects for the same type. Class, array, wildcard, and
 * type variable uses with matching components and annotations get one key. Variable keys keep the
 * symbol and attached bound identities, so separate captures stay distinct. Intersections and other
 * types use object identity.
 */
final class RecordingGraph {

  /**
   * Receives each javac type for which this graph builds a new key. Only tests set it, to check
   * that a diagnostic keys each type once.
   */
  @VisibleForTesting static volatile @Nullable Consumer<Type> shapeListener;

  /**
   * Receives the LHS type of each concrete comparison that runs rather than reusing an earlier run.
   * Only tests set it, to count the comparisons a diagnostic repeats.
   */
  @VisibleForTesting static volatile @Nullable Consumer<Type> concreteListener;

  /**
   * Receives the RHS type argument of each wildcard containment check that runs rather than reusing
   * an earlier run. Only tests set it, to count the checks a diagnostic repeats.
   */
  @VisibleForTesting static volatile @Nullable Consumer<Type> wildcardListener;

  /** An annotated class type. Its children are interned keys, so hashing it walks no type graph. */
  private record ClassTypeKey(
      CheckIdenticalNullabilityVisitor.ParameterizationKey parameterization,
      boolean raw,
      List<Symbol.TypeSymbol> annotations) {}

  /** An array's component key and the annotations on this dimension. */
  private record ArrayTypeKey(Object component, List<Symbol.TypeSymbol> annotations) {}

  /** A wildcard's stated constraint. An implicit upper bound comes from its containing type. */
  private record WildcardTypeKey(
      BoundKind kind, @Nullable Object bound, List<Symbol.TypeSymbol> annotations) {}

  /**
   * A use of a type variable or capture. The variable symbol identifies its declaration or capture
   * conversion. Use-site annotations, attached bounds, and the captured wildcard determine how the
   * use is compared.
   */
  private record TypeVariableKey(
      Equivalence.Wrapper<Symbol.TypeSymbol> declaration,
      Equivalence.Wrapper<Type> upperBound,
      Equivalence.Wrapper<Type> lowerBound,
      @Nullable Object capturedWildcard,
      List<Symbol.TypeSymbol> annotations) {}

  /** The identity guard for recursive bounds whose enclosing captures keep changing. */
  private record WildcardPair(Equivalence.Wrapper<Type> lhs, Equivalence.Wrapper<Type> rhs) {}

  private record ConcretePair(Object lhs, Object rhs) {}

  private record CompletedComparison(
      boolean result, NullabilityMismatches.SharedComparison trace) {}

  private final NullabilityMismatches mismatches;
  private final Map<Object, NullabilityMismatches.WildcardComparison> wildcards = new HashMap<>();
  private final Map<WildcardPair, NullabilityMismatches.WildcardComparison> active =
      new HashMap<>();
  private final Map<ConcretePair, CompletedComparison> completed = new HashMap<>();
  private final IdentityHashMap<Type, Object> byIdentity = new IdentityHashMap<>();
  private final Map<Object, Object> keys = new HashMap<>();

  /** Creates the graph for one root comparison, whose rejections go to {@code mismatches}. */
  RecordingGraph(NullabilityMismatches mismatches) {
    this.mismatches = mismatches;
  }

  /** Returns the interned key for {@code type}. */
  Object key(@Nullable Type type) {
    if (type == null) {
      return Equivalence.identity().wrap(null);
    }
    Object cached = byIdentity.get(type);
    if (cached != null) {
      return cached;
    }
    Object interned = keys.computeIfAbsent(shape(type), ignored -> new Object());
    byIdentity.put(type, interned);
    return interned;
  }

  /** Returns the components of a recording key, or the type identity for other types. */
  private Object shape(Type type) {
    var listener = shapeListener;
    if (listener != null) {
      listener.accept(type);
    }
    if (type instanceof Type.ClassType classType && !classType.isIntersection()) {
      return new ClassTypeKey(
          CheckIdenticalNullabilityVisitor.ParameterizationKey.of(classType, this::key),
          classType.isRaw(),
          annotations(classType));
    }
    if (type instanceof Type.ArrayType array) {
      return new ArrayTypeKey(key(array.elemtype), annotations(array));
    }
    if (type instanceof Type.WildcardType wildcard) {
      return new WildcardTypeKey(
          wildcard.kind,
          wildcard.kind == BoundKind.UNBOUND ? null : key(wildcard.type),
          annotations(wildcard));
    }
    if (type instanceof Type.TypeVar variable) {
      return new TypeVariableKey(
          Equivalence.identity().wrap(variable.tsym),
          Equivalence.identity().wrap(variable.getUpperBound()),
          Equivalence.identity().wrap(variable.getLowerBound()),
          variable instanceof Type.CapturedType capture ? key(capture.wildcard) : null,
          annotations(variable));
    }
    return Equivalence.identity().wrap(type);
  }

  /** Returns the declarations of the type-use annotations on one node. */
  private static List<Symbol.TypeSymbol> annotations(Type type) {
    return type.getAnnotationMirrors().stream().map(annotation -> annotation.type.tsym).toList();
  }

  /**
   * Runs {@code comparison} of two concrete types the first time this pair of keys is compared, and
   * records its rejections. A later comparison of the same pair adds the first run's recorded
   * rejections at the current position and returns the first run's result.
   */
  boolean compareConcrete(Type lhsType, Type rhsType, BooleanSupplier comparison) {
    ConcretePair pair = new ConcretePair(key(lhsType), key(rhsType));
    CompletedComparison previous = completed.get(pair);
    if (previous != null) {
      mismatches.reuse(previous.trace());
      return previous.result();
    }
    var listener = concreteListener;
    if (listener != null) {
      listener.accept(lhsType);
    }
    var trace = new NullabilityMismatches.SharedComparison(this::key);
    var saved = mismatches.begin(trace);
    try {
      boolean result = comparison.getAsBoolean();
      completed.put(pair, new CompletedComparison(result, trace));
      return result;
    } finally {
      mismatches.restore(saved);
    }
  }

  /**
   * Runs {@code comparison} of a formal wildcard with an actual type argument the first time it
   * meets this containment check, and records its rejections.
   *
   * <p>When the visitor reaches the same check again, by {@code key} or by the identity of the two
   * types, this method adds the first run's recorded rejections at the current position and returns
   * {@code true} without running the comparison, even where the first run rejected. The root result
   * stays right: the visitor combines every result with a logical AND, so the first run's {@code
   * false} reaches the root through the caller of the first run. Unlike {@link #compareConcrete},
   * the graph stores no result for a wildcard check: a recursive bound can reach the check again
   * while the first run is still computing it, and {@code true} keeps the root result right whether
   * or not the first run has finished.
   *
   * @param key equal for two containment checks the visitor treats as the same check. It is the
   *     visitor's {@code ContainmentKey}, typed {@code Object} so that the record stays private to
   *     the visitor.
   */
  boolean compareWildcard(
      Type.WildcardType lhsWildcard, Type rhsTypeArgument, Object key, BooleanSupplier comparison) {
    var pair =
        new WildcardPair(
            Equivalence.identity().wrap(lhsWildcard), Equivalence.identity().wrap(rhsTypeArgument));
    var previous = active.get(pair);
    if (previous == null) {
      previous = wildcards.get(key);
    }
    if (previous != null) {
      mismatches.reuse(previous);
      return true;
    }
    var listener = wildcardListener;
    if (listener != null) {
      listener.accept(rhsTypeArgument);
    }
    var trace = new NullabilityMismatches.WildcardComparison(this::key);
    wildcards.put(key, trace);
    active.put(pair, trace);
    var saved = mismatches.begin(trace);
    try {
      return comparison.getAsBoolean();
    } finally {
      mismatches.restore(saved);
      active.remove(pair);
    }
  }
}
