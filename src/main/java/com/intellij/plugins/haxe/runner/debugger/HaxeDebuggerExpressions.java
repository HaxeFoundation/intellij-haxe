package com.intellij.plugins.haxe.runner.debugger;

import com.intellij.openapi.editor.Document;
import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.TextRange;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.lang.util.HaxeExpressionUtil;
import com.intellij.plugins.haxe.model.HaxeAbstractEnumModel;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.HaxeEnumValueFieldModel;
import com.intellij.plugins.haxe.model.HaxeFieldModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.type.SpecificHaxeClassReference;
import com.intellij.plugins.haxe.model.type.SpecificTypeReference;
import com.intellij.plugins.haxe.util.HaxeElementGenerator;
import com.intellij.psi.PsiDocumentManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiTreeUtil;
import com.intellij.xdebugger.evaluation.ExpressionInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class HaxeDebuggerExpressions {
  private static final int MAX_CONSTANT_DEPTH = 16;

  private HaxeDebuggerExpressions() {
  }

  public static @Nullable ExpressionInfo atOffset(@NotNull Project project, @NotNull Document document, int offset,
                                                  boolean sideEffectsAllowed) {
    PsiFile file = PsiDocumentManager.getInstance(project).getPsiFile(document);
    PsiElement leaf = file != null ? file.findElementAt(offset) : null;
    if (leaf == null) return null;
    if (leaf.getParent() instanceof HaxeThisExpression) return new ExpressionInfo(leaf.getTextRange());
    if (!(leaf.getParent() instanceof HaxeIdentifier identifier)) return null;

    PsiElement named = identifier.getParent();
    if (named instanceof HaxeComponentName) {
      return isVariableName(named) ? new ExpressionInfo(named.getTextRange()) : null;
    }
    if (!(named instanceof HaxeReferenceExpression reference) || !isValue(reference)) return null;
    if (!sideEffectsAllowed && (isCallee(reference) || hasSideEffects(reference))) return null;

    TextRange range = reference.getTextRange();
    if (DumbService.isDumb(project)) return new ExpressionInfo(range);
    PsiElement resolved = reference.resolve();
    if (resolved instanceof HaxeClass) return null;
    String constant = reference.getQualifier() == null && resolved instanceof HaxeFieldDeclaration field ? constantText(field, 0) : null;
    return new ExpressionInfo(range, constant, reference.getText());
  }

  public static @NotNull String withConstantsInlined(@NotNull PsiElement expression) {
    String inlined = inlineReferences(expression, 0, false);
    return inlined != null ? inlined : expression.getText();
  }

  public static @Nullable String constantName(@NotNull Project project, @NotNull PsiElement context,
                                              @NotNull String expression, @NotNull String value) {
    PsiFile fragment = HaxeElementGenerator.createExpressionCodeFragment(project, expression, context, false);
    HaxeExpression wrapper = PsiTreeUtil.getChildOfType(fragment, HaxeExpression.class);
    HaxeExpression root = PsiTreeUtil.getChildOfType(wrapper, HaxeExpression.class);
    if (root == null || !root.getText().equals(expression.trim())) return null;
    SpecificTypeReference type = HaxeExpressionEvaluator.evaluate(root, null).result.tryUnwrapNullType().getType();
    HaxeClassModel model = type instanceof SpecificHaxeClassReference reference ? reference.getHaxeClassModel() : null;
    if (!(model instanceof HaxeAbstractEnumModel enumAbstract)) return null;
    for (HaxeFieldModel field : valuesOf(enumAbstract)) {
      String constant = constantText(field, 0);
      if (constant != null && plainValue(constant).equals(plainValue(value))) return field.getName();
    }
    return null;
  }

  private static String plainValue(String literal) {
    try {
      return Integer.toString(Integer.decode(literal));
    }
    catch (NumberFormatException e) {
      return StringUtil.unquoteString(literal);
    }
  }

  private static boolean isVariableName(PsiElement componentName) {
    PsiElement declaration = componentName.getParent();
    return declaration instanceof HaxeLocalVarDeclaration
           || declaration instanceof HaxeParameter
           || declaration instanceof HaxeRestParameter
           || declaration instanceof HaxeFieldDeclaration
           || declaration instanceof HaxeValueIterator
           || declaration instanceof HaxeIteratorkey
           || declaration instanceof HaxeIteratorValue
           || declaration instanceof HaxeSwitchCaseCapture
           || declaration instanceof HaxeEnumExtractedValueReference;
  }

  private static boolean isValue(HaxeReferenceExpression reference) {
    PsiElement parent = PsiTreeUtil.skipParentsOfType(reference, HaxeReferenceExpression.class);
    return !(parent instanceof HaxeType
             || parent instanceof HaxePropertyAccessor
             || parent instanceof HaxeImportStatement
             || parent instanceof HaxeUsingStatement
             || parent instanceof HaxePackageStatement);
  }

  private static boolean isCallee(HaxeReferenceExpression reference) {
    return reference.getParent() instanceof HaxeCallExpression call && call.getExpression() == reference;
  }

  private static boolean hasSideEffects(HaxeReferenceExpression reference) {
    return PsiTreeUtil.findChildOfAnyType(reference, HaxeCallExpression.class, HaxeNewExpression.class, HaxeAssignExpression.class,
                                          HaxePrefixExpression.class, HaxePostfixExpression.class, HaxeFunctionLiteral.class) != null;
  }

  private static @Nullable String constantText(HaxeFieldDeclaration field, int depth) {
    return field.getModel() instanceof HaxeFieldModel model && isInlined(model) ? constantText(model, depth) : null;
  }

  private static boolean isInlined(HaxeFieldModel field) {
    if (field instanceof HaxeEnumValueFieldModel value) return value.isAbstractType();
    return field.isStatic() && field.isInline();
  }

  private static @Nullable String constantText(HaxeFieldModel field, int depth) {
    if (depth > MAX_CONSTANT_DEPTH) return null;
    HaxeExpression initializer = field.getInitializerExpression();
    if (initializer == null) return field instanceof HaxeEnumValueFieldModel ? implicitValue(field) : null;
    if (initializer instanceof HaxeUnsafeCastExpression cast) initializer = cast.getExpression();
    if (isPlainString(initializer)) return initializer.getText();
    if (initializer == null || !HaxeExpressionUtil.isConstantExpression(initializer)) return null;
    String text = inlineReferences(initializer, depth + 1, true);
    return text == null || initializer instanceof HaxeConstantExpression || initializer instanceof HaxeReferenceExpression
           ? text : "(" + text + ")";
  }

  private static @Nullable String implicitValue(HaxeFieldModel field) {
    if (!(field.getDeclaringClass() instanceof HaxeAbstractEnumModel declaring)) return null;
    SpecificTypeReference underlying = declaring.getUnderlyingType();
    if (underlying == null) return null;
    underlying = underlying.createHolder().tryUnwrapNullType().getType();
    if (underlying.isString()) return StringUtil.wrapWithDoubleQuote(field.getName());
    if (!underlying.isInt()) return null;
    int next = 0;
    for (HaxeFieldModel candidate : valuesOf(declaring)) {
      HaxeExpression initializer = candidate.getInitializerExpression();
      if (initializer != null) {
        try {
          next = Integer.decode(initializer.getText());
        }
        catch (NumberFormatException e) {
          return null;
        }
      }
      if (candidate.getBasePsi() == field.getBasePsi()) return Integer.toString(next);
      next++;
    }
    return null;
  }

  private static List<HaxeFieldModel> valuesOf(HaxeAbstractEnumModel enumAbstract) {
    return enumAbstract.getValuesStream().filter(HaxeFieldModel.class::isInstance).map(HaxeFieldModel.class::cast).toList();
  }

  private static boolean isPlainString(@Nullable HaxeExpression expression) {
    HaxeStringLiteralExpression literal = expression instanceof HaxeStringLiteralExpression string
                                          ? string : PsiTreeUtil.getChildOfType(expression, HaxeStringLiteralExpression.class);
    return literal != null
           && literal.getTextLength() == expression.getTextLength()
           && literal.getShortTemplateEntryList().isEmpty()
           && literal.getLongTemplateEntryList().isEmpty();
  }

  private static @Nullable String inlineReferences(PsiElement expression, int depth, boolean all) {
    int start = expression.getTextRange().getStartOffset();
    List<Replacement> replacements = new ArrayList<>();
    for (HaxeReferenceExpression reference : PsiTreeUtil.collectElementsOfType(expression, HaxeReferenceExpression.class)) {
      TextRange range = reference.getTextRange().shiftLeft(start);
      if (replacements.stream().anyMatch(outer -> outer.range().contains(range))) continue;
      String constant = reference.resolve() instanceof HaxeFieldDeclaration field ? constantText(field, depth) : null;
      if (constant != null) {
        replacements.add(new Replacement(range, constant));
      }
      else if (all) {
        return null;
      }
    }
    replacements.sort(Comparator.comparingInt((Replacement replacement) -> replacement.range().getStartOffset()).reversed());
    String text = expression.getText();
    for (Replacement replacement : replacements) {
      text = replacement.range().replace(text, replacement.text());
    }
    return text;
  }

  private record Replacement(TextRange range, String text) {
  }
}
