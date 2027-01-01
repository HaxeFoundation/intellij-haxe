package com.intellij.plugins.haxe.ide.inspections.style;

import com.intellij.codeInspection.ProblemsHolder;
import com.intellij.plugins.haxe.lang.psi.HaxeClass;
import com.intellij.plugins.haxe.lang.psi.HaxeFunctionLiteral;
import com.intellij.plugins.haxe.lang.psi.HaxeObjectLiteral;
import com.intellij.plugins.haxe.lang.psi.HaxeStringLiteralExpression;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiElementVisitor;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeBundle;
import com.intellij.plugins.haxe.ide.annotator.HaxeProblemReporter;
import com.intellij.plugins.haxe.model.fixer.HaxeSurroundFixer;
import com.intellij.plugins.haxe.ide.annotator.semantics.HaxeStringTemplateUtils;
import com.intellij.plugins.haxe.ide.inspections.HaxeInspection;
import com.intellij.plugins.haxe.ide.refactoring.HaxeRefactoringUtil;

import java.util.Collections;
import java.util.Set;

/** Interpolation in double-quoted strings, where $ does not interpolate. */
public class HaxeStringInterpolationQuoteInspection extends HaxeInspection {

  @Override
  public @NotNull PsiElementVisitor buildVisitor(@NotNull ProblemsHolder holder, boolean isOnTheFly) {
    return checkVisitor(holder, HaxeStringLiteralExpression.class, HaxeStringInterpolationQuoteInspection::check);
  }


  public static void check(@NotNull HaxeStringLiteralExpression psi, @NotNull HaxeProblemReporter reporter) {
    Set<String> names = HaxeStringTemplateUtils.namesInDoubleQuotes(psi);
    boolean hasExpression = HaxeStringTemplateUtils.hasExpressionInDoubleQuotes(psi);
    if (!hasExpression && names.isEmpty()) return;
    if (hasExpression
        || !Collections.disjoint(names, HaxeRefactoringUtil.collectUsedNames(psi))
        || names.stream().anyMatch(name -> isArrowParameter(name, psi) || isMember(name, psi))) {
      reporter.problem(HighlightSeverity.WARNING,
                       HaxeBundle.message(
                         "haxe.semantic.inspection.message.expression.that.contains.string.interpolation.should.be.wrapped.with.single.quotes"))
        .range(psi)
        .withFix(HaxeSurroundFixer.replaceQuotesWithSingleQuotes(psi))
        .create();
    }
  }

  private static boolean isArrowParameter(@NotNull String name, @NotNull PsiElement place) {
    for (HaxeFunctionLiteral function = PsiTreeUtil.getParentOfType(place, HaxeFunctionLiteral.class);
         function != null;
         function = PsiTreeUtil.getParentOfType(function, HaxeFunctionLiteral.class)) {
      if (function.getOpenParameterList() != null && function.getOpenParameterList().textMatches(name)) return true;
    }
    return false;
  }

  private static boolean isMember(@NotNull String name, @NotNull PsiElement place) {
    HaxeClass enclosing = PsiTreeUtil.getParentOfType(place, HaxeClass.class);
    while (enclosing instanceof HaxeObjectLiteral) {
      enclosing = PsiTreeUtil.getParentOfType(enclosing, HaxeClass.class);
    }
    return enclosing != null && enclosing.getModel().getMember(name, null) != null;
  }

}
