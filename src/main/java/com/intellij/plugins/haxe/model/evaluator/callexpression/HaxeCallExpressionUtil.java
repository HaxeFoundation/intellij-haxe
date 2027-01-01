package com.intellij.plugins.haxe.model.evaluator.callexpression;

import com.intellij.openapi.progress.ProgressIndicatorProvider;
import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.HaxeMethodModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeEvaluationTaint;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluatorContext;
import com.intellij.plugins.haxe.model.type.*;
import com.intellij.plugins.haxe.util.HaxeResolveUtil;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.intellij.plugins.haxe.lang.psi.impl.HaxeReferenceUtil.wrapTypeInClassOrEnum;
import static java.util.function.Predicate.not;

public class HaxeCallExpressionUtil {


  public static HaxeCallExpressionContext createContextForMethodCall(@NotNull List<SpecificTypeReference> arguments,
                                                                     @NotNull HaxeMethodModel methodModel,
                                                                     @Nullable HaxeGenericResolver resolver
  ) {
    return createContextForMethodCall(arguments,methodModel,resolver, null);
  }

  @NotNull
  public static HaxeCallExpressionContext createContextForMethodCall(@NotNull List<SpecificTypeReference> arguments,
                                                                              @NotNull HaxeMethodModel methodModel,
                                                                              @Nullable HaxeGenericResolver resolver,
                                                                              @Nullable SpecificHaxeClassReference callie
  ) {

    List<CallExpressionArgumentModel> argumentList = getArgumentList(arguments);
    List<CallExpressionParameterModel> parameterList = getParameterList(methodModel);
    ResultHolder returnType = methodModel.getReturnType(null);
    HaxeGenericResolver methodGenericResolver = methodModel.getGenericResolver(resolver);

    HaxeClassModel declaringClass = methodModel.getDeclaringClass();
    if (declaringClass != null) {
      HaxeGenericResolver MethodsClassResolver = declaringClass.getGenericResolver(resolver);
      methodGenericResolver.addAll(MethodsClassResolver);
    }


    HaxeCallExpressionContext evaluation = new HaxeCallExpressionContext(argumentList, parameterList, returnType, resolver, methodGenericResolver);

    evaluation.isMacroMethod = methodModel.isMacro();
    evaluation.isStaticMethod = methodModel.isStatic();
    evaluation.isEnumConstructor = false;
    evaluation.callie = callie;
    return evaluation;
  }

  @NotNull
  public static HaxeCallExpressionContextContainer createContextForMethodCall(@NotNull HaxeCallExpression callExpression,
                                                                              @Nullable SpecificTypeReference assignHint,
                                                                              @NotNull HaxeMethod method) {
    HaxeMethodModel methodModel = method.getModel();

    List<HaxeMethodModel> methodModels = new ArrayList<>();
    methodModels.add(methodModel);
    methodModels.addAll(methodModel.getOverloadsFromMeta());

      List<HaxeCallExpressionContext> list = new ArrayList<>();

      for (HaxeMethodModel model : methodModels) {
          HaxeCallExpressionContext contextForMethodCall = createContextForMethodCall(callExpression, assignHint, method, model);
          list.add(contextForMethodCall);
      }
      return HaxeCallExpressionContextContainer.create(list);

  }

  @NotNull
  public static HaxeCallExpressionContextContainer createContextForMethodCall(@NotNull HaxeCallExpression callExpression,
                                                                              @NotNull HaxeMethod method) {
    return createContextForMethodCall(callExpression, null, method);
  }

  /**
   * Evaluate-with-hole: builds the contexts WITHOUT evaluating the argument
   * at {@code holeArgumentIndex} (expression-list index). Usage-driven
   * inference asks a call for the parameter type at an argument's position;
   * evaluating that argument would recurse into the very question being
   * asked - the hole removes the re-entry instead of guarding it.
   */
  @NotNull
  public static HaxeCallExpressionContextContainer createContextForMethodCall(@NotNull HaxeCallExpression callExpression,
                                                                              @NotNull HaxeMethod method,
                                                                              int holeArgumentIndex) {
    HaxeMethodModel methodModel = method.getModel();

    List<HaxeMethodModel> methodModels = new ArrayList<>();
    methodModels.add(methodModel);
    methodModels.addAll(methodModel.getOverloadsFromMeta());

    List<HaxeCallExpressionContext> list = new ArrayList<>();
    for (HaxeMethodModel model : methodModels) {
      list.add(createContextForMethodCall(callExpression, null, method, model, holeArgumentIndex));
    }
    return HaxeCallExpressionContextContainer.create(list);
  }

  @NotNull
  private static HaxeCallExpressionContext createContextForMethodCall(@NotNull HaxeCallExpression callExpression,
                                                                      @Nullable SpecificTypeReference assignHint,
                                                                      @NotNull HaxeMethod methodPsi,
                                                                      @NotNull HaxeMethodModel methodModel
  ) {
    return createContextForMethodCall(callExpression, assignHint, methodPsi, methodModel, -1);
  }

  @NotNull
  private static HaxeCallExpressionContext createContextForMethodCall(@NotNull HaxeCallExpression callExpression,
                                                                     @Nullable SpecificTypeReference assignHint,
                                                                    @NotNull HaxeMethod methodPsi,
                                                                    @NotNull HaxeMethodModel methodModel,
                                                                    int holeArgumentIndex
  ) {
    ProgressIndicatorProvider.checkCanceled();

    HaxeGenericResolver genericResolver = new HaxeGenericResolver();

    HaxeGenericResolver parentResolver = HaxeGenericResolverUtil.generateResolverFromScopeParents(callExpression);
    HaxeGenericResolver methodResolver = methodModel.getGenericResolver(parentResolver);

    genericResolver.addAll(parentResolver);
    genericResolver.addAll(methodResolver);

    HaxeClassModel declaringClass = methodModel.getDeclaringClass();
    if (declaringClass != null) {
      HaxeGenericResolver MethodsClassResolver = declaringClass.getGenericResolver(parentResolver);
      genericResolver.addAll(MethodsClassResolver);
    }

    List<CallExpressionArgumentModel> argumentList = getArgumentList(callExpression, holeArgumentIndex);
    List<CallExpressionParameterModel> parameterList = getParameterList(methodModel);
    ResultHolder returnType = methodModel.getReturnType(null);
    boolean isStaticExtension = callExpression.resolveIsStaticExtension();

    SpecificHaxeClassReference callieClass = null;
    SpecificTypeReference callieType = tryGetCallieType(callExpression, methodPsi, isStaticExtension);
    if (callieType instanceof SpecificHaxeClassReference classReference) {
      if (!classReference.isUnknown()) {
        callieClass = classReference;
        genericResolver.addAll(callieClass.getGenericResolver());
      }
    }

    HaxeGenericResolver methodTranslatedResolver = translateResolverToMethodDeclaringClass(genericResolver, callieClass, methodPsi);

    boolean canCache = argumentList.stream().allMatch(CallExpressionArgumentModel::isCanCache) && returnType.isCacheable();

    HaxeCallExpressionContext evaluation = new HaxeCallExpressionContext(argumentList, parameterList, returnType, parentResolver, methodTranslatedResolver);
    evaluation.assignHint = tryCastAssignHintToReturnType(assignHint, returnType); // casting to returnType to make sure typeParams matches.
    evaluation.isStaticExtension = isStaticExtension;
    evaluation.isMacroMethod = methodModel.isMacro();
    evaluation.isStaticMethod = methodModel.isStatic();
    evaluation.isBindCall = isBindCall(callExpression);
    evaluation.isInEnumValueMatchArgument = isInEnumValueMatchArgument(callExpression);
    evaluation.isEnumValueMatchCallExpression = EnumValueMatchUtil.isPatternMatcher(methodPsi);
    evaluation.isEnumConstructor = methodPsi instanceof HaxeEnumValueDeclarationConstructor;
    evaluation.callie = callieType;
    evaluation.canCache = canCache;


    return evaluation;
  }

  /** The call sits, at any depth, inside an {@code EnumValue.match(...)} call, whose arguments may be enum-constructor patterns. */
  private static boolean isInEnumValueMatchArgument(@NotNull HaxeCallExpression callExpression) {
    HaxeCallExpression parent = PsiTreeUtil.getParentOfType(callExpression, HaxeCallExpression.class);
    while (parent != null) {
      if (EnumValueMatchUtil.isPatternMatcherCall(parent)) return true;
      parent = PsiTreeUtil.getParentOfType(parent, HaxeCallExpression.class);
    }
    return false;
  }

  private static @Nullable SpecificTypeReference tryCastAssignHintToReturnType(@Nullable SpecificTypeReference assignHint, ResultHolder returnType) {
    if (returnType != null && !returnType.isUnknown() && returnType.isClassType()) {
      if (assignHint instanceof SpecificHaxeClassReference hintClassReference) {
        SpecificHaxeClassReference returnTypeClass = returnType.getClassType();
        if (returnTypeClass != null) {
          SpecificHaxeClassReference castedHint = hintClassReference.tryCastTo(returnTypeClass);
          if (castedHint != null && !castedHint.isSameTypeAndGenerics(returnTypeClass)) {
            return castedHint;
          }
        }
      }
    }
    return assignHint;
  }

  @NotNull
  public static HaxeCallExpressionContext createContextForFunctionCall(@NotNull HaxeCallExpression callExpression,
                                                                       @NotNull SpecificFunctionReference function) {
    return createContextForFunctionCall(callExpression, function, -1);
  }

  /**
   * Variant for usage-search queries: the argument at holeArgumentIndex is
   * not evaluated (its type is what the query exists to determine) but still
   * occupies its slot for parameter alignment.
   */
  @NotNull
  public static HaxeCallExpressionContext createContextForFunctionCall(@NotNull HaxeCallExpression callExpression,
                                                                       @NotNull SpecificFunctionReference function,
                                                                       int holeArgumentIndex) {
    ProgressIndicatorProvider.checkCanceled();

    HaxeGenericResolver genericResolver = HaxeGenericResolverUtil.generateResolverFromScopeParents(callExpression);

    List<CallExpressionArgumentModel> argumentList = getArgumentList(callExpression, holeArgumentIndex);
    List<CallExpressionParameterModel> parameterList = getParameterList(function);
    ResultHolder returnType = function.getReturnType();


    HaxeCallExpressionContext evaluation = new HaxeCallExpressionContext(argumentList, parameterList, returnType, genericResolver, null);
    SpecificTypeReference callie = tryGetCallieType(callExpression, null, evaluation.isStaticExtension);
    evaluation.isStaticExtension = false;
    evaluation.isMacroMethod = false;
    evaluation.isStaticMethod = false;
    evaluation.isBindCall = isBindCall(callExpression);
    evaluation.callie = callie;

    return evaluation;
  }

  public static boolean isBindCall(@NotNull HaxeCallExpression callExpression) {
    HaxeExpression expression = callExpression.getExpression();
    if (expression != null && expression.getLastChild().textMatches("bind")) {
      HaxeReference left = HaxeResolveUtil.getLeftReference(expression);
      if (left != null) {
        ResultHolder result = HaxeExpressionEvaluator.evaluate(left).result;
        return result.isFunctionType();
      }
    }
    return false;
  }

  // NOTE: Abstract types can have overloads for constructors as long as they are inlined
  // to ensure we got the right overload we do a resolve on new expression (resolves to constructor)
  private static List<HaxeMethodModel> getConstructorsModelForNewExpression(@NotNull HaxeNewExpression newExpression) {
    PsiElement constructor = newExpression.resolve();
    if(constructor instanceof  HaxeConstructorDeclaration declaration) {
      List<HaxeMethodModel> methodModels = new ArrayList<>();
      HaxeMethodModel model = declaration.getModel();
      List<HaxeMethodModel> overloadsFromMeta = model.getOverloadsFromMeta();
      methodModels.add(model);
      methodModels.addAll(overloadsFromMeta);
      return methodModels;
    }else if (constructor instanceof HaxeLocalFunctionDeclaration declaration) {
      // most likely an metadata overload  ex.  @:overload(fn..)
      return List.of(declaration.getModel());
    }else if(constructor == null){
      // resolve failed, probably parameter mismatch (we look up type and find list of normal/not-overload constructors)
      ResultHolder typeFromType = HaxeTypeResolver.getTypeFromType(newExpression.getType());
      SpecificHaxeClassReference classType = typeFromType.getClassType();
      if(!typeFromType.isUnknown() && classType != null) {
        HaxeClassModel haxeClassModel = classType.getHaxeClassModel();
        if(haxeClassModel != null) {
            return haxeClassModel.getConstructors(null);
        }
      }
    }
    return List.of();
  }

  @NotNull
  public static HaxeCallExpressionContextContainer createContextForConstructorCall(@NotNull HaxeNewExpression newExpression) {
    List<HaxeMethodModel> methodModels = getConstructorsModelForNewExpression(newExpression);
    List<HaxeCallExpressionContext> list = new ArrayList<>();
    for (HaxeMethodModel methodModel : methodModels) {
      ProgressIndicatorProvider.checkCanceled();
      HaxeCallExpressionContext call = createContextForConstructorCall(newExpression, methodModel, null);
      list.add(call);
    }
    return HaxeCallExpressionContextContainer.create(list);

  }

  public static HaxeCallExpressionContextContainer createContextForConstructorCall(@NotNull HaxeNewExpression newExpression, HaxeMethodModel methodModel) {
    List<HaxeMethodModel> methodModels =  new ArrayList<>(methodModel.getOverloadsFromMeta());
    methodModels.add(methodModel);
    List<HaxeCallExpressionContext> list = new ArrayList<>();
    for (HaxeMethodModel model : methodModels) {
      ProgressIndicatorProvider.checkCanceled();
      HaxeCallExpressionContext call = createContextForConstructorCall(newExpression, model, null);
      list.add(call);
    }
    return HaxeCallExpressionContextContainer.create(list);
  }

  @NotNull
  public static HaxeCallExpressionContextContainer createContextForConstructorCall(@NotNull HaxeNewExpression newExpression, @Nullable ResultHolder assignHint) {
    return createContextForConstructorCall(newExpression, assignHint, -1);
  }

  /**
   * Variant for usage-search queries: the argument at holeArgumentIndex is
   * not evaluated (its type is what the query exists to determine) but still
   * occupies its slot for parameter alignment.
   */
  @NotNull
  public static HaxeCallExpressionContextContainer createContextForConstructorCall(@NotNull HaxeNewExpression newExpression,
                                                                                   @Nullable ResultHolder assignHint,
                                                                                   int holeArgumentIndex) {
    List<HaxeMethodModel> methodModels = getConstructorsModelForNewExpression(newExpression);
    List<HaxeCallExpressionContext> list = new ArrayList<>();
    for (HaxeMethodModel methodModel : methodModels) {
      ProgressIndicatorProvider.checkCanceled();
      HaxeCallExpressionContext call = createContextForConstructorCall(newExpression, methodModel, assignHint, holeArgumentIndex);
      list.add(call);
    }
    return HaxeCallExpressionContextContainer.create(list);

  }
  public static HaxeCallExpressionContext createContextForConstructorCall(@NotNull HaxeNewExpression newExpression, HaxeMethodModel methodModel, @Nullable ResultHolder assignHint) {
    return createContextForConstructorCall(newExpression, methodModel, assignHint, -1);
  }

  private static HaxeCallExpressionContext createContextForConstructorCall(@NotNull HaxeNewExpression newExpression,
                                                                           HaxeMethodModel methodModel,
                                                                           @Nullable ResultHolder assignHint,
                                                                           int holeArgumentIndex) {

    HaxeGenericResolver genericResolver = HaxeGenericResolverUtil.generateResolverFromScopeParents(newExpression);
    List<CallExpressionArgumentModel> argumentList = getArgumentList(newExpression, holeArgumentIndex);
    ResultHolder type = HaxeTypeResolver.getTypeFromType(newExpression.getType());
    SpecificHaxeClassReference classType = type.getClassType();
    boolean canCache = type.isCacheable() && argumentList.stream().allMatch(CallExpressionArgumentModel::isCanCache);
    if (classType != null) {
      SpecificTypeReference typeRef = classType.fullyResolveTypeDefAndUnwrapNullTypeReference();
      if (typeRef instanceof SpecificHaxeClassReference classReference ) {
        HaxeGenericResolver referenceGenericResolver = classReference.getGenericResolver();
        HaxeClassModel classModel = classReference.getHaxeClassModel();
        if (classModel != null) {
          HaxeMethodModel constructorModel = null;
          // abstract types can have inline overloads
          PsiElement resolve = newExpression.getType().getReferenceExpression().resolve();
          if(resolve instanceof HaxeConstructor constructor) {

          }
          if (methodModel != null) {
            constructorModel = methodModel;
          }else {
            constructorModel = classModel.getConstructor(genericResolver);
          }
          if (constructorModel != null) {
            List<CallExpressionParameterModel> parameterList = getParameterList(constructorModel);

            // we want the resolver to have constraints for any method typeParameters and any ClassParameters
            // this so that we can "inherit" types from arguments for our resolver
            HaxeGenericResolver constructorResolver = constructorModel.getGenericResolver(genericResolver);
            HaxeGenericResolver classResolver = classModel.getGenericResolver(genericResolver);
            constructorResolver.addAll(classResolver);

            constructorResolver.addAll(referenceGenericResolver);
            // Note we use "type" directly from new expression and not the fully resolved one, or the one from constructorModel
            // we do this to make sure  we return typedefs if thats what the input was.
            HaxeCallExpressionContext evaluation = new HaxeCallExpressionContext(argumentList, parameterList, type, constructorResolver, null);
            evaluation.assignHint = assignHint != null ? assignHint.getType() : null;
            evaluation.isStaticExtension = false;
            evaluation.isMacroMethod = false;
            evaluation.isStaticMethod = false;
            evaluation.isEnumConstructor = false; // enums dont use the new keyword
            evaluation.isConstructor = true;
            evaluation.canCache = canCache;
            return evaluation;
          }
        }
      }
    }
    return null;
  }


  private static List<CallExpressionParameterModel> getParameterList(@NotNull SpecificFunctionReference function) {
    return function.getArguments().stream()
            .filter(not(HaxeArgument::isVoid))
            .map(CallExpressionParameterModel::fromFunctionArgument)
            .toList();
  }


  private static @NotNull List<CallExpressionParameterModel> getParameterList(HaxeMethodModel methodModel) {
    return methodModel.getParameters().stream()
      .map(CallExpressionParameterModel::fromParameter)
      .toList();
  }

  public static @NotNull SpecificTypeReference inferFromExpectedType(@Nullable PsiElement expression,
                                                                     @NotNull SpecificTypeReference type,
                                                                     @NotNull SpecificTypeReference expected) {
    if (!type.createHolder().isOrContainsTypeParameters() && !hasDynamicTypeArgument(type)) return type;
    if (expected.isUnknown() || expected.canAssign(type)) return type;
    while (expression instanceof HaxeParenthesizedExpression parenthesized) {
      expression = parenthesized.getExpression();
    }
    if (!(expression instanceof HaxeCallExpression callExpression)) return type;
    HaxeGenericResolver resolver = HaxeGenericResolverUtil.generateResolverFromScopeParents(callExpression);
    resolver.setAssignHint(expected.createHolder());
    ResultHolder inferred = HaxeExpressionEvaluator
      .evaluateWithRecursionGuard(callExpression, new HaxeExpressionEvaluatorContext(callExpression), resolver).result;
    return !inferred.isUnknown() && expected.canAssign(inferred.getType()) ? inferred.getType() : type;
  }

  private static boolean hasDynamicTypeArgument(@NotNull SpecificTypeReference type) {
    return type instanceof SpecificHaxeClassReference reference && Arrays.stream(reference.getSpecifics()).anyMatch(ResultHolder::isDynamic);
  }

  private static @NotNull List<CallExpressionArgumentModel> getArgumentList(@NotNull HaxeCallExpression callExpression) {
    return getArgumentList(callExpression, -1);
  }

  private static @NotNull List<CallExpressionArgumentModel> getArgumentList(@NotNull HaxeCallExpression callExpression,
                                                                            int holeArgumentIndex) {
    List<CallExpressionArgumentModel> argumentList = new ArrayList<>();
    HaxeCallExpressionList expressionListPsi = callExpression.getExpressionList();
    if (expressionListPsi != null) {
      List<HaxeExpression> expressions = expressionListPsi.getExpressionList();
      for (int i = 0; i < expressions.size(); i++) {
        HaxeExpression expression = expressions.get(i);
        ProgressIndicatorProvider.checkCanceled();
        if (i == holeArgumentIndex) {
          argumentList.add(CallExpressionArgumentModel.holeArgument(expression));
          continue;
        }
        long taintMark = HaxeEvaluationTaint.mark();
        ResultHolder result = HaxeExpressionEvaluator.evaluateWithRecursionGuard(expression).result;
        // Note: incomplete and canCache answer different questions:
        // - canCache: is the type OBJECT safe to keep in a cache at all
        //   (valid PSI etc., see ResultHolder.isCacheable)?
        // - incomplete: might a later evaluation know MORE than this one?
        //   An argument whose type came out Unknown counts as incomplete,
        //   not as uncacheable - the evaluation is still stored, just
        //   marked dirty so consumers never treat it as the final answer
        //   (see HaxeEvaluationTaint).
        // Refusing to cache on Unknown instead would mean files whose
        // types never settle rebuild every call context on every query.
        boolean incomplete = HaxeEvaluationTaint.taintedSince(taintMark) || result.isUnknown();
        boolean canCache = result.isCacheable();
        CallExpressionArgumentModel model = CallExpressionArgumentModel.create(expression, result.getType(), canCache, incomplete);
        argumentList.add(model);
      }
    }
    return argumentList;
  }
  private static @NotNull List<CallExpressionArgumentModel> getArgumentList(@NotNull HaxeNewExpression newExpression,
                                                                            int holeArgumentIndex) {
    List<CallExpressionArgumentModel> argumentList = new ArrayList<>();
      List<HaxeExpression> expressions = newExpression.getExpressionList();
      for (int i = 0; i < expressions.size(); i++) {
        HaxeExpression expression = expressions.get(i);
        ProgressIndicatorProvider.checkCanceled();
          if (i == holeArgumentIndex) {
            argumentList.add(CallExpressionArgumentModel.holeArgument(expression));
            continue;
          }
          long taintMark = HaxeEvaluationTaint.mark();
          ResultHolder result = HaxeExpressionEvaluator.evaluateWithRecursionGuard(expression).result;
          // same incomplete semantics as the call-expression variant above
          boolean incomplete = HaxeEvaluationTaint.taintedSince(taintMark) || result.isUnknown();
          CallExpressionArgumentModel model = CallExpressionArgumentModel.create(expression, result.getType(), result.isCacheable(), incomplete);
          argumentList.add(model);
      }
    return argumentList;
  }

  private static @NotNull List<CallExpressionArgumentModel> getArgumentList(@NotNull List<SpecificTypeReference> types) {
    List<CallExpressionArgumentModel> argumentList = new ArrayList<>();
    for (SpecificTypeReference type : types) {
      ProgressIndicatorProvider.checkCanceled();
      CallExpressionArgumentModel model = CallExpressionArgumentModel.create(type.getElementContext(), type, false);
      argumentList.add(model);
    }
    return argumentList;
  }

  private static @NotNull HaxeGenericResolver translateResolverToMethodDeclaringClass(HaxeGenericResolver callExpressionResolver,
                                                                                      SpecificHaxeClassReference callie,
                                                                                      @NotNull HaxeMethod method) {
    if (callie == null) return  callExpressionResolver;
    if (callie.getHaxeClass() == null) return  callExpressionResolver;

    HaxeClassModel declaringClass = method.getModel().getDeclaringClass();
    if (declaringClass == null)return  callExpressionResolver;

    HaxeClass callieClass = callie.getHaxeClass();
    HaxeClass methodOwnerClass = declaringClass.haxeClass;
    return callExpressionResolver.translateFromTo(callieClass, methodOwnerClass);
  }


  @NotNull
  public static SpecificTypeReference tryGetCallieType(@NotNull HaxeCallExpression callExpression) {
    return tryGetCallieType(callExpression, null, false);
  }
  @NotNull
  public static SpecificTypeReference tryGetCallieType(@NotNull HaxeCallExpression callExpression,  @Nullable HaxeMethod method, boolean extensionMethod) {


    HaxeExpression expression = callExpression.getExpression();
    if (expression != null) {
      @NotNull PsiElement[] children = expression.getChildren();
      // if we got more than one child we are a chain and need to resolve the chain to know correct class
      if (children.length > 1) {
        PsiElement child = children[children.length - 2];
        // if extension method  and callie is a specific class or Enum, wrap type in Enum<T> or CLass<T>
        if(extensionMethod && child instanceof HaxeReferenceExpression referenceExpression) {
          PsiElement resolve = referenceExpression.resolve();
          if (resolve instanceof  HaxeClass haxeClass) {
            return wrapTypeInClassOrEnum(referenceExpression, haxeClass).getType();
          }
        }
        HaxeExpressionEvaluatorContext evaluatorContext = new HaxeExpressionEvaluatorContext(child);
        ResultHolder result = HaxeExpressionEvaluator.evaluateWithRecursionGuard(child, evaluatorContext, null).result;
        if (!result.isUnknown()) return result.getType(); // can be any "type" class/function/enum

      }else {
        // if only 1 child then we are calling on default "this" class reference
        HaxeClass type = PsiTreeUtil.getStubOrPsiParentOfType(callExpression.getExpression(), HaxeClass.class);
        if(type != null) {
          HaxeClassModel model = type.getModel();
          SpecificHaxeClassReference classType = model.getInstanceType().getClassType();
          if(classType != null) return classType;
        }
      }
    }
    // fallback: if we know the method we know its class (but need to check if used as extension method)
    if (! extensionMethod && method !=  null) {
      HaxeClassModel classModel = method.getModel().getDeclaringClass();
      if(classModel != null) {
        SpecificHaxeClassReference classType = classModel.getInstanceType().getClassType();
        if(classType != null) return classType;
      }
    }

    return SpecificTypeReference.getUnknown(callExpression);
  }
}

