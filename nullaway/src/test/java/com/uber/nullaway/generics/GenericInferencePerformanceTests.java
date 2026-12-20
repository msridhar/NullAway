package com.uber.nullaway.generics;

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;
import static com.google.errorprone.BugPattern.SeverityLevel.SUGGESTION;
import static com.google.errorprone.matchers.Description.NO_MATCH;

import com.google.common.collect.ImmutableSet;
import com.google.errorprone.BugPattern;
import com.google.errorprone.CompilationTestHelper;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Type;
import com.uber.nullaway.LibraryModels.PolyNullLocation;
import com.uber.nullaway.NullAway;
import com.uber.nullaway.Nullness;
import com.uber.nullaway.handlers.Handler;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.Test;

/** Tests reuse of inference results and bounded work for nested dataflow queries. */
public class GenericInferencePerformanceTests {

  @Test
  public void nestedDataflowQueriesAvoidRepeatedEnclosingInference() {
    String expression = "\"leaf\"";
    for (int level = 0; level < 6; level++) {
      expression = "join(" + expression + ", " + expression + ")";
    }
    // Allow joint inference of each call's own subtree while rejecting repeated inference of the
    // entire balanced expression for each call.
    checkNestedCallInferenceWork(expression, 24);
  }

  @Test
  public void nestedDataflowQueriesAfterContradictionsAvoidRepeatedConstraintGeneration() {
    // Each call needs one lookup. Generating constraints again for every later call took 2,016
    // lookups for a chain of 63 calls.
    checkNestedCallInferenceWork("join(null, ".repeat(63) + "\"leaf\"" + ")".repeat(63), 2);
  }

  @Test
  public void invocationReturnQueryInfersRepeatedLocalOnce() {
    checkVarInitializerInference("readLocal");
  }

  @Test
  public void mapValueQueryInfersRepeatedLocalOnce() {
    checkVarInitializerInference("readMapLocal");
  }

  @Test
  public void enhancedForElementQueryInfersRepeatedLocalOnce() {
    checkVarInitializerInference("readEnhancedForLocal");
  }

  @Test
  public void varLocalIsReinferredAfterProvisionalLambdaScope() {
    checkVarInitializerInference("readLambdaLocal");
  }

  /** Counts initializer inference for the named method in the shared fixture. */
  private void checkVarInitializerInference(String methodName) {
    CompilationTestHelper.newInstance(VarLocalInferenceWorkChecker.class, getClass())
        .setArgs(
            JSpecifyJavacConfig.withJSpecifyModeArgs(
                List.of(
                    "-XepOpt:NullAway:OnlyNullMarked=true",
                    "-XepOpt:VarLocalInferenceWorkChecker:Method=" + methodName)))
        .addSourceLines(
            "Test.java",
            """
            import java.util.Map;
            import java.util.function.Function;
            import org.jspecify.annotations.NullMarked;
            import org.jspecify.annotations.Nullable;

            @NullMarked
            class Test {
              static <T extends @Nullable Object> T initialize(T value) { return value; }
              static <T extends @Nullable Object> Map<String, T> initializeMap(T value) {
                throw new AssertionError();
              }
              static <T extends @Nullable Object> T choose(T first, T second) { return second; }
              static <T extends @Nullable Object> Map<String, T> chooseMap(
                  Map<String, T> first, Map<String, T> second) { return second; }
              static <T extends @Nullable Object> T apply(T seed, Function<T, T> fn) {
                return fn.apply(seed);
              }

              @Nullable String readLocal(@Nullable String seed) {
                var local = initialize(seed);
                return choose(local, local);
              }

              boolean readMapLocal(@Nullable String seed) {
                var first = initializeMap(seed);
                var local = chooseMap(first, first);
                return local.containsKey("key");
              }

              void readEnhancedForLocal(@Nullable String seed) {
                var first = initializeMap(seed);
                var local = chooseMap(first, first);
                for (var value : local.values()) {}
              }

              @Nullable String readLambdaLocal(@Nullable String seed) {
                return apply(seed, supplied -> {
                  var local = initialize(supplied);
                  return choose(local, local);
                });
              }
            }
            """)
        .doTest();
  }

  @Test
  public void repeatedQueriesReuseStandalonePolyNullInference() {
    CompilationTestHelper.newInstance(PolyNullInferenceWorkChecker.class, getClass())
        .setArgs(
            JSpecifyJavacConfig.withJSpecifyModeArgs(
                List.of("-XepOpt:NullAway:OnlyNullMarked=true")))
        .addSourceLines(
            "Test.java",
            """
            import java.util.Optional;
            import java.util.function.Function;
            import org.jspecify.annotations.NullMarked;
            import org.jspecify.annotations.Nullable;

            @NullMarked
            class Test {
              static @Nullable String fallback() { return null; }
              static <T extends @Nullable Object> T consume(T seed, Function<T, T> use) {
                return use.apply(seed);
              }

              @Nullable String useFallback(Optional<String> optional) {
                return optional.orElseGet(Test::fallback);
              }

              @Nullable String useFallbackInsideLambda(Optional<String> optional, boolean choice) {
                return consume("seed", supplied -> {
                  var result = optional.orElseGet(Test::fallback);
                  return choice ? result : result;
                });
              }
            }
            """)
        .doTest();
  }

  /**
   * Checks the bound on executable-type lookups for an expression with 63 calls to {@code join}.
   */
  private void checkNestedCallInferenceWork(String expression, int maxLookupsPerCall) {
    CompilationTestHelper.newInstance(InferenceWorkChecker.class, getClass())
        .setArgs(
            JSpecifyJavacConfig.withJSpecifyModeArgs(
                List.of(
                    "-XepOpt:NullAway:OnlyNullMarked=true",
                    "-XepOpt:InferenceWorkChecker:MaxLookupsPerCall=" + maxLookupsPerCall)))
        .addSourceLines(
            "Test.java",
            """
            import org.jspecify.annotations.NullMarked;
            @NullMarked
            class Test {
              static <T> T join(T first, T second) { return first; }
              String nestedCalls() {
                return %s;
              }
            }
            """
                .formatted(expression))
        .doTest();
  }

  /** Counts executable-type modeling while exercising the return-nullness API used by dataflow. */
  @BugPattern(summary = "Checks bounded generic inference work", severity = SUGGESTION)
  public static final class InferenceWorkChecker extends BugChecker
      implements BugChecker.MethodTreeMatcher {

    /** Queries calls in evaluation order without caching provisional dataflow inference results. */
    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
      if (!tree.getName().contentEquals("nestedCalls")) {
        return NO_MATCH;
      }
      NullAway analysis = new NullAway(state.errorProneOptions().getFlags());
      AtomicInteger executableTypes = new AtomicInteger();
      Handler handler =
          new Handler() {
            @Override
            public Type.MethodType onOverrideMethodType(
                Symbol.MethodSymbol method,
                Type.MethodType methodType,
                VisitorState state,
                @Nullable MethodInvocationTree invocation) {
              if (method.getSimpleName().contentEquals("join")
                  && methodType.getReturnType() instanceof Type.TypeVar) {
                executableTypes.incrementAndGet();
              }
              return methodType;
            }
          };
      GenericsChecks checks = new GenericsChecks(analysis, analysis.getConfig(), handler);
      DataflowQueryScanner scanner = new DataflowQueryScanner(checks, state);
      scanner.scan(state.getPath(), null);
      assertThat(scanner.calls).isEqualTo(63);
      int maxLookupsPerCall =
          state
              .errorProneOptions()
              .getFlags()
              .getInteger("InferenceWorkChecker:MaxLookupsPerCall")
              .orElseThrow();
      assertThat(executableTypes.get()).isAtMost(maxLookupsPerCall * scanner.calls);
      assertThat(executableTypes.get()).isAtLeast(scanner.calls);
      return NO_MATCH;
    }
  }

  /**
   * Counts initializer inference during dataflow queries and after provisional lambda inference.
   */
  @BugPattern(summary = "Checks reuse of var initializer inference", severity = SUGGESTION)
  public static final class VarLocalInferenceWorkChecker extends BugChecker
      implements BugChecker.CompilationUnitTreeMatcher {

    /** Checks the named fixture method, failing if it is missing. */
    @Override
    public Description matchCompilationUnit(CompilationUnitTree unit, VisitorState state) {
      String methodName =
          state
              .errorProneOptions()
              .getFlags()
              .get("VarLocalInferenceWorkChecker:Method")
              .orElseThrow();
      ClassTree fixture = (ClassTree) unit.getTypeDecls().get(0);
      MethodTree method =
          fixture.getMembers().stream()
              .filter(MethodTree.class::isInstance)
              .map(MethodTree.class::cast)
              .filter(candidate -> candidate.getName().contentEquals(methodName))
              .findFirst()
              .orElseThrow(() -> new AssertionError("Missing fixture method " + methodName));
      checkInitializerLookups(method, state.withPath(TreePath.getPath(unit, method)));
      return NO_MATCH;
    }

    /** Counts initializer inference across invocation queries and ordinary type lookups. */
    private void checkInitializerLookups(MethodTree tree, VisitorState state) {
      String name = tree.getName().toString();
      NullAway analysis = new NullAway(state.errorProneOptions().getFlags());
      CompilationUnitTree unit = state.getPath().getCompilationUnit();
      analysis.matchCompilationUnit(unit, state.withPath(new TreePath(unit)));
      AtomicInteger initializerLookups = new AtomicInteger();
      Handler handler =
          new Handler() {
            @Override
            public Type.MethodType onOverrideMethodType(
                Symbol.MethodSymbol method,
                Type.MethodType methodType,
                VisitorState state,
                @Nullable MethodInvocationTree invocation) {
              Type returnType = methodType.getReturnType();
              if ((method.getSimpleName().contentEquals("initialize")
                      && returnType instanceof Type.TypeVar)
                  || (method.getSimpleName().contentEquals("initializeMap")
                      && returnType.getTypeArguments().get(1) instanceof Type.TypeVar)) {
                initializerLookups.incrementAndGet();
              }
              return methodType;
            }
          };
      GenericsChecks checks = new GenericsChecks(analysis, analysis.getConfig(), handler);
      var statements = tree.getBody().getStatements();
      for (var statement : statements) {
        if (statement instanceof VariableTree local) {
          checks.registerVarLocalDeclaration(TreePath.getPath(state.getPath(), local));
        }
      }
      var lastStatement = statements.get(statements.size() - 1);
      if (lastStatement instanceof EnhancedForLoopTree loop) {
        var iterable = loop.getExpression();
        VisitorState iterableState = state.withPath(TreePath.getPath(state.getPath(), iterable));
        checkDataflowQueries(
            iterable,
            () -> checks.getEnhancedForLoopElementNullness(iterable, iterableState, true),
            initializerLookups);
        return;
      }
      ReturnTree returnTree = (ReturnTree) lastStatement;
      MethodInvocationTree call = (MethodInvocationTree) returnTree.getExpression();
      TreePath callPath = TreePath.getPath(state.getPath(), call);
      VisitorState callState = state.withPath(callPath);
      if (name.equals("readLambdaLocal")) {
        checkLambdaLocal(checks, call, callPath, callState, initializerLookups);
        return;
      }
      boolean mapQuery = name.equals("readMapLocal");
      checkDataflowQueries(
          call,
          mapQuery
              ? () -> checks.getMapValueNullnessAtInvocation(call, callPath, callState)
              : () ->
                  checks.getGenericReturnNullnessAtInvocation(
                      ASTHelpers.getSymbol(call), call, callPath, callState, true),
          initializerLookups);
      if (mapQuery) {
        var receiver = ((MemberSelectTree) call.getMethodSelect()).getExpression();
        VisitorState receiverState = state.withPath(TreePath.getPath(callPath, receiver));
        int lookupsBefore = initializerLookups.get();
        for (int query = 1; query <= 2; query++) {
          Type receiverType = checks.getTreeType(receiver, receiverState);
          assertWithMessage("map receiver type on ordinary lookup %s", query)
              .that(receiverType)
              .isNotNull();
          assertWithMessage("initializer lookups after ordinary lookup %s", query)
              .that(initializerLookups.get() - lookupsBefore)
              .isEqualTo(1);
        }
      }
    }

    /** Checks that each dataflow query uses the inferred initializer type once. */
    private static void checkDataflowQueries(
        ExpressionTree expression,
        Supplier<Nullness> queryNullness,
        AtomicInteger initializerLookups) {
      for (int query = 1; query <= 2; query++) {
        assertWithMessage("inferred nullness for %s, query %s", expression, query)
            .that(queryNullness.get())
            .isEqualTo(Nullness.NULLABLE);
        assertWithMessage("initializer lookups after query %s of %s", query, expression)
            .that(initializerLookups.get())
            .isEqualTo(query);
      }
    }

    /** Checks that a later lookup recomputes the local type with solved lambda parameters. */
    private static void checkLambdaLocal(
        GenericsChecks checks,
        MethodInvocationTree call,
        TreePath callPath,
        VisitorState callState,
        AtomicInteger initializerLookups) {
      assertThat(
              checks.getGenericReturnNullnessAtInvocation(
                  ASTHelpers.getSymbol(call), call, callPath, callState, false))
          .isEqualTo(Nullness.NULLABLE);
      assertWithMessage("initializer lookups while constraining %s", call)
          .that(initializerLookups.get())
          .isEqualTo(1);
      var lambda = (LambdaExpressionTree) call.getArguments().get(1);
      var body = (BlockTree) lambda.getBody();
      var lambdaReturn = (ReturnTree) body.getStatements().get(1);
      var local = ((MethodInvocationTree) lambdaReturn.getExpression()).getArguments().get(0);
      VisitorState localState = callState.withPath(TreePath.getPath(callPath, local));
      assertWithMessage("type of %s after inferring %s", local, call)
          .that(checks.getTreeType(local, localState))
          .isNotNull();
      assertWithMessage("initializer lookups after resolving %s in %s", local, call)
          .that(initializerLookups.get())
          .isEqualTo(2);
    }
  }

  /**
   * Counts standalone PolyNull inference runs through {@link
   * Handler#onMethodReferenceReturnNullnessHint}.
   */
  @BugPattern(summary = "Checks reuse of standalone PolyNull inference", severity = SUGGESTION)
  public static final class PolyNullInferenceWorkChecker extends BugChecker
      implements BugChecker.MethodTreeMatcher {

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
      if (!tree.getName().contentEquals("useFallback")
          && !tree.getName().contentEquals("useFallbackInsideLambda")) {
        return NO_MATCH;
      }
      NullAway analysis = new NullAway(state.errorProneOptions().getFlags());
      CompilationUnitTree unit = state.getPath().getCompilationUnit();
      analysis.matchCompilationUnit(unit, state.withPath(new TreePath(unit)));
      AtomicInteger inferenceRuns = new AtomicInteger();
      Handler handler =
          new Handler() {
            @Override
            public ImmutableSet<PolyNullLocation> onGetPolyNullLocations(
                Symbol.MethodSymbol method, VisitorState state) {
              return analysis.getHandler().onGetPolyNullLocations(method, state);
            }

            @Override
            public NullnessHint onMethodReferenceReturnNullnessHint(
                Symbol.MethodSymbol referencedMethod,
                Symbol.MethodSymbol functionalInterfaceMethod,
                Type.MethodType functionalInterfaceMethodType,
                boolean isUnbound,
                VisitorState state) {
              inferenceRuns.incrementAndGet();
              return NullnessHint.UNKNOWN;
            }
          };
      GenericsChecks checks = new GenericsChecks(analysis, analysis.getConfig(), handler);
      ReturnTree returnTree = (ReturnTree) tree.getBody().getStatements().get(0);
      MethodInvocationTree call = (MethodInvocationTree) returnTree.getExpression();
      TreePath callPath = TreePath.getPath(state.getPath(), call);
      VisitorState callState = state.withPath(callPath);
      for (int query = 1; query <= 2; query++) {
        assertWithMessage("return nullness of %s, query %s", call, query)
            .that(
                checks.getGenericReturnNullnessAtInvocation(
                    ASTHelpers.getSymbol(call), call, callPath, callState, false))
            .isEqualTo(Nullness.NULLABLE);
      }
      assertWithMessage("standalone PolyNull inference runs in %s", tree.getName())
          .that(inferenceRuns.get())
          .isEqualTo(1);
      return NO_MATCH;
    }
  }

  /** Queries a call after its arguments, as dataflow does. */
  private static final class DataflowQueryScanner
      extends TreePathScanner<@Nullable Void, @Nullable Void> {
    private final GenericsChecks checks;
    private final VisitorState state;
    private int calls;

    DataflowQueryScanner(GenericsChecks checks, VisitorState state) {
      this.checks = checks;
      this.state = state;
    }

    /** Checks the inferred nullness of each call in evaluation order. */
    @Override
    public @Nullable Void visitMethodInvocation(MethodInvocationTree call, @Nullable Void unused) {
      super.visitMethodInvocation(call, null);
      calls++;
      assertThat(
              checks.getGenericReturnNullnessAtInvocation(
                  ASTHelpers.getSymbol(call),
                  call,
                  getCurrentPath(),
                  state.withPath(getCurrentPath()),
                  true))
          .isEqualTo(Nullness.NONNULL);
      return null;
    }
  }
}
