package com.intellij.plugins.haxe.lang.psi;

import com.intellij.plugins.haxe.lang.lexer.HaxeTokenTypes;
import com.intellij.plugins.haxe.lang.psi.impl.HaxeInactiveBody;
import com.intellij.plugins.haxe.model.HaxeBaseMemberModel;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeCallExpressionEvaluatorCacheService;
import com.intellij.plugins.haxe.model.evaluator.HaxeCallExpressionEvaluatorCacheService.HoleEvaluation;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.evaluator.callexpression.HaxeCallExpressionEvaluation;
import com.intellij.plugins.haxe.model.evaluator.callexpression.HaxeCallExpressionUtil;
import com.intellij.plugins.haxe.model.type.HaxeArgument;
import com.intellij.plugins.haxe.model.type.HaxeNull;
import com.intellij.plugins.haxe.model.type.HaxeTypeResolver;
import com.intellij.plugins.haxe.model.type.HaxeTypeUtils;
import com.intellij.plugins.haxe.model.type.ResultHolder;
import com.intellij.plugins.haxe.model.type.SpecificFunctionReference;
import com.intellij.plugins.haxe.model.type.SpecificHaxeClassReference;
import com.intellij.plugins.haxe.model.type.SpecificTypeReference;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class HaxeExpectedType {

  private static final int MAX_ALIASES = 20;

  private HaxeExpectedType() {
  }

  @Nullable
  static ResultHolder of(@NotNull PsiElement element) {
    PsiElement parent = element.getParent();
    if (parent == null) return null;
    if (passesItsTypeTo(element, parent)) return of(parent);
    return switch (parent) {
      case HaxeTypeCheckExpr check -> checkedType(check);
      case HaxeVarInit init -> taggedType(init.getParent());
      case HaxeAssignExpression assign -> ofAssignedValue(element, assign);
      case HaxeReturnStatement ignored -> ofReturnValue(parent);
      case HaxeFunctionLiteral function -> isArrowFunction(function) ? ofBody(function) : null;
      case HaxeCallExpressionList arguments -> ofArgument(element, arguments);
      case HaxeNewExpression creation -> ofConstructorArgument(element, creation);
      case HaxeObjectLiteralElement field -> fieldType(of(field.getParent()), field.getName());
      case HaxeExpressionList list -> list.getParent() instanceof HaxeArrayLiteral literal ? elementType(of(literal)) : null;
      case HaxeMapInitializerExpression entry -> ofMapEntry(element, entry);
      default -> null;
    };
  }

  private static boolean passesItsTypeTo(@NotNull PsiElement element, @NotNull PsiElement parent) {
    return switch (parent) {
      case HaxeParenthesizedExpression ignored -> true;
      case HaxeValueExpression ignored -> true;
      case HaxeValueInitBlock ignored -> true;
      case HaxeGuardedStatement ignored -> true;
      case HaxeElseStatement ignored -> true;
      case HaxeSwitchBlock ignored -> true;
      case HaxeDefaultCase ignored -> true;
      case HaxeTryStatement ignored -> true;
      case HaxeDoWhileBody ignored -> true;
      case HaxeCatchStatement ignored -> !(element instanceof HaxeParameter);
      case HaxeTernaryExpression ternary -> ternary.getGuardExpression() != element;
      case HaxeIfStatement ignored -> element instanceof HaxeGuardedStatement || element instanceof HaxeElseStatement;
      case HaxeSwitchStatement ignored -> element instanceof HaxeSwitchBlock;
      case HaxeSwitchCase ignored -> element instanceof HaxeSwitchCaseBlock;
      case HaxeSwitchCaseBlock ignored -> isLast(element);
      case HaxeBlockStatement ignored -> isLast(element);
      case HaxeForStatement ignored -> isLast(element) && isComprehension(parent);
      case HaxeWhileStatement ignored -> element instanceof HaxeDoWhileBody && isComprehension(parent);
      default -> false;
    };
  }

  private static boolean isLast(@NotNull PsiElement element) {
    PsiElement next = element;
    do {
      next = PsiTreeUtil.getNextSiblingOfType(next, HaxePsiCompositeElement.class);
    }
    while (next instanceof HaxeInactiveBody);
    return next == null;
  }

  private static boolean isComprehension(@NotNull PsiElement loop) {
    PsiElement parent = loop.getParent();
    while (parent instanceof HaxeForStatement || parent instanceof HaxeWhileStatement || parent instanceof HaxeDoWhileBody
           || parent instanceof HaxeIfStatement || parent instanceof HaxeGuardedStatement || parent instanceof HaxeElseStatement
           || parent instanceof HaxeBlockStatement || parent instanceof HaxeParenthesizedExpression) {
      parent = parent.getParent();
    }
    return parent instanceof HaxeExpressionList;
  }

  @Nullable
  private static ResultHolder checkedType(@NotNull HaxeTypeCheckExpr check) {
    HaxeTypeOrAnonymous type = check.getTypeOrAnonymous();
    if (type != null) return HaxeTypeResolver.getTypeFromTypeOrAnonymous(type);
    HaxeFunctionType functionType = check.getFunctionType();
    return functionType == null ? null : HaxeTypeResolver.getTypeFromFunctionType(functionType);
  }

  @Nullable
  private static ResultHolder taggedType(@NotNull PsiElement declaration) {
    HaxeTypeTag typeTag = PsiTreeUtil.getStubChildOfType(declaration, HaxeTypeTag.class);
    return typeTag == null ? null : HaxeTypeResolver.getTypeFromTypeTag(typeTag, declaration);
  }

  @Nullable
  private static ResultHolder ofAssignedValue(@NotNull PsiElement value, @NotNull HaxeAssignExpression assign) {
    List<HaxeExpression> operands = assign.getExpressionList();
    if (operands.size() != 2 || operands.getLast() != value) return null;
    String operator = assign.getAssignOperation().getText();
    if (!operator.equals("=") && !operator.equals("??=")) return null;
    if (operands.getFirst() instanceof HaxeArrayAccessExpression element) return ofAssignedElement(element);
    return HaxeExpressionEvaluator.evaluate(operands.getFirst(), null).result;
  }

  @Nullable
  private static ResultHolder ofAssignedElement(@NotNull HaxeArrayAccessExpression element) {
    ResultHolder collection = HaxeExpressionEvaluator.evaluate(element.getExpressionList().getFirst(), null).result;
    SpecificTypeReference type = unwrapped(collection);
    return type != null && type.isArray() ? elementType(collection) : null;
  }

  @Nullable
  private static ResultHolder ofReturnValue(@NotNull PsiElement returnStatement) {
    PsiElement function = PsiTreeUtil.getParentOfType(returnStatement, HaxeFunctionLiteral.class, HaxeMethod.class);
    if (function == null) return null;
    ResultHolder declared = function instanceof HaxeFunctionLiteral literal ? ofBody(literal) : taggedType(function);
    return declared != null && !declared.isUnknown() ? declared : ofEarlierReturn(returnStatement, function);
  }

  @Nullable
  private static ResultHolder ofEarlierReturn(@NotNull PsiElement returnStatement, @NotNull PsiElement function) {
    for (HaxeReturnStatement earlier : PsiTreeUtil.findChildrenOfType(function, HaxeReturnStatement.class)) {
      if (PsiTreeUtil.isAncestor(earlier, returnStatement, false)) return null;
      HaxeExpression value = earlier.getExpression();
      if (value == null || PsiTreeUtil.getParentOfType(earlier, HaxeFunctionLiteral.class, HaxeMethod.class) != function) continue;
      ResultHolder type = HaxeExpressionEvaluator.evaluate(value, null).result;
      SpecificTypeReference known = unwrapped(type);
      if (known != null && !known.isUnknown() && !(known.getConstant() instanceof HaxeNull)) return type;
    }
    return null;
  }

  @Nullable
  private static ResultHolder ofBody(@NotNull HaxeFunctionLiteral function) {
    ResultHolder declared = taggedType(function);
    return declared != null ? declared : returnType(of(function));
  }

  private static boolean isArrowFunction(@NotNull HaxeFunctionLiteral function) {
    return function.getNode().findChildByType(HaxeTokenTypes.KFUNCTION) == null;
  }

  @Nullable
  private static ResultHolder ofArgument(@NotNull PsiElement argument, @NotNull HaxeCallExpressionList arguments) {
    if (!(arguments.getParent() instanceof HaxeCallExpression call) || call.getExpression() == null) return null;
    int index = arguments.getExpressionList().indexOf(argument);
    if (index < 0) return null;
    if (call.getExpression() instanceof HaxeReference callee && callee.resolve() instanceof HaxeMethod method) {
      HoleEvaluation evaluated = HaxeCallExpressionEvaluatorCacheService.cachedHoleEvaluation(method, call, index);
      if (evaluated == null) return null;
      return parameterType(evaluated.evaluation(), evaluated.staticExtension() ? index + 1 : index);
    }
    if (!(unwrapped(HaxeExpressionEvaluator.evaluate(call.getExpression(), null).result) instanceof SpecificFunctionReference function)) return null;
    List<HaxeArgument> parameters = function.getArguments();
    return index < parameters.size() ? parameters.get(index).getType() : null;
  }

  @Nullable
  private static ResultHolder ofConstructorArgument(@NotNull PsiElement argument, @NotNull HaxeNewExpression creation) {
    int index = creation.getExpressionList().indexOf(argument);
    if (index < 0) return null;
    HaxeCallExpressionEvaluation evaluation = HaxeCallExpressionUtil.createContextForConstructorCall(creation).evaluateContexts();
    return evaluation == null ? null : parameterType(evaluation, index);
  }

  @Nullable
  private static ResultHolder parameterType(@NotNull HaxeCallExpressionEvaluation evaluation, int argumentIndex) {
    ResultHolder type = evaluation.getParameterType(evaluation.getParameterForArgument(argumentIndex));
    if (type == null) return null;
    ResultHolder bound = evaluation.getCallExpressionResolver().withoutUnknowns().resolve(type);
    return bound == null || bound.isUnknown() ? type : bound;
  }

  @Nullable
  private static ResultHolder ofMapEntry(@NotNull PsiElement element, @NotNull HaxeMapInitializerExpression entry) {
    SpecificTypeReference map = entry.getParent().getParent() instanceof HaxeMapLiteral literal ? unwrapped(of(literal)) : null;
    HaxeTypeUtils.MapKeyValueTypes types = map == null ? null : HaxeTypeUtils.tryFindMapKeyValueTypes(map);
    if (types == null) return null;
    return entry.getLeftHand() == element ? types.key() : types.value();
  }

  @Nullable
  static ResultHolder returnType(@Nullable ResultHolder type) {
    return unwrapped(type) instanceof SpecificFunctionReference function ? function.getReturnType() : null;
  }

  @Nullable
  private static ResultHolder elementType(@Nullable ResultHolder type) {
    if (!(unwrapped(type) instanceof SpecificHaxeClassReference resolved)) return null;
    return resolved.isArray() ? onlyTypeArgument(resolved) : typeArgumentBehindAliases(type.getClassType());
  }

  @Nullable
  private static ResultHolder typeArgumentBehindAliases(@NotNull SpecificHaxeClassReference type) {
    ResultHolder found = null;
    SpecificTypeReference current = type;
    for (int depth = 0; depth < MAX_ALIASES && current instanceof SpecificHaxeClassReference alias; depth++) {
      ResultHolder argument = onlyTypeArgument(alias);
      if (alias.isNullType()) {
        current = argument == null ? null : argument.getType();
      }
      else {
        if (argument != null) found = argument;
        current = alias.isTypeDef() ? alias.resolveTypeDefOfClassOrTypeParam() : null;
      }
    }
    return found;
  }

  @Nullable
  private static ResultHolder onlyTypeArgument(@NotNull SpecificHaxeClassReference type) {
    ResultHolder[] typeArguments = type.getSpecifics();
    return typeArguments.length == 1 ? typeArguments[0] : null;
  }

  @Nullable
  private static ResultHolder fieldType(@Nullable ResultHolder type, @Nullable String name) {
    if (name == null || !(unwrapped(type) instanceof SpecificHaxeClassReference structure)) return null;
    if (structure.isDynamic()) return onlyTypeArgument(structure);
    HaxeClassModel model = structure.getHaxeClassModel();
    if (model == null || !structure.isAnonymousType() && !model.isStructInit()) return null;
    HaxeBaseMemberModel member = model.getMember(name, null);
    return member == null ? null : member.getResultType(structure.getGenericResolver());
  }

  @Nullable
  private static SpecificTypeReference unwrapped(@Nullable ResultHolder type) {
    if (type == null) return null;
    return type.getType() instanceof SpecificHaxeClassReference reference
           ? reference.fullyResolveTypeDefAndUnwrapNullTypeReference()
           : type.getType();
  }
}
