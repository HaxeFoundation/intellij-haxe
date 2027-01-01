package com.intellij.plugins.haxe.util;

import com.intellij.plugins.haxe.lang.psi.HaxeFile;
import com.intellij.plugins.haxe.lang.psi.HaxeImportStatement;
import com.intellij.plugins.haxe.lang.psi.HaxeInactiveModuleList;
import com.intellij.plugins.haxe.lang.psi.HaxeMethod;
import com.intellij.plugins.haxe.lang.psi.HaxeModule;
import com.intellij.plugins.haxe.lang.psi.impl.HaxeInactiveBody;
import com.intellij.plugins.haxe.lang.util.HaxeConditionalExpression;
import com.intellij.plugins.haxe.model.HaxeImportModel;
import com.intellij.psi.PsiElement;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.intellij.plugins.haxe.lang.lexer.HaxeTokenTypeSets.PPEXPRESSION;
import static com.intellij.plugins.haxe.lang.lexer.HaxeTokenTypes.*;

public final class HaxeMacroContextImports {

  private static final String MACRO_DEFINE = "macro";

  private HaxeMacroContextImports() {
  }

  public static boolean isInMacroFunction(@NotNull PsiElement element) {
    HaxeMethod method = PsiTreeUtil.getStubOrPsiParentOfType(element, HaxeMethod.class);
    while (method != null) {
      if (method.isMacro()) return true;
      method = PsiTreeUtil.getStubOrPsiParentOfType(method, HaxeMethod.class);
    }
    return false;
  }

  @NotNull
  public static List<HaxeImportModel> of(@NotNull HaxeFile file) {
    return CachedValuesManager.getCachedValue(file, () -> CachedValueProvider.Result.create(collect(file), file));
  }

  @NotNull
  private static List<HaxeImportModel> collect(@NotNull HaxeFile file) {
    Map<String, String> definitions = new HashMap<>(HaxeConditionalExpression.definitionsFor(file.getProject(), file));
    definitions.put(MACRO_DEFINE, HaxeConditionalExpression.FLAG_DEFINE_VALUE);
    List<HaxeImportModel> imports = new ArrayList<>();
    collectFromBranches(file, definitions, imports);
    for (HaxeModule module : PsiTreeUtil.getChildrenOfTypeAsList(file, HaxeModule.class)) {
      collectFromBranches(module, definitions, imports);
    }
    return List.copyOf(imports);
  }

  private static void collectFromBranches(@NotNull PsiElement parent,
                                          @NotNull Map<String, String> definitions,
                                          @NotNull List<HaxeImportModel> imports) {
    for (HaxeInactiveBody branch : PsiTreeUtil.getChildrenOfTypeAsList(parent, HaxeInactiveBody.class)) {
      if (!isLive(branch, definitions)) continue;
      HaxeInactiveModuleList content = PsiTreeUtil.getChildOfType(branch, HaxeInactiveModuleList.class);
      if (content == null) continue;
      for (HaxeImportStatement statement : content.getImportStatementList()) {
        imports.add(statement.getModel());
      }
      collectFromBranches(content, definitions, imports);
    }
  }

  private static boolean isLive(@NotNull HaxeInactiveBody branch, @NotNull Map<String, String> definitions) {
    StringBuilder condition = new StringBuilder();
    boolean ownDirective = true;
    int depth = 0;
    for (PsiElement leaf = PsiTreeUtil.prevLeaf(branch); leaf != null; leaf = PsiTreeUtil.prevLeaf(leaf)) {
      IElementType type = leaf.getNode().getElementType();
      if (type == PPEND) {
        depth++;
      }
      else if (depth > 0) {
        if (type == PPIF) depth--;
      }
      else if (type == PPEXPRESSION) {
        condition.insert(0, leaf.getText());
      }
      else if (type == PPELSE) {
        ownDirective = false;
      }
      else if (type == PPIF || type == PPELSEIF) {
        HaxeConditionalExpression expression = HaxeConditionalExpression.fromCondition(condition.toString());
        if (expression == null || expression.evaluate(definitions) != ownDirective) return false;
        if (type == PPIF) return true;
        condition.setLength(0);
        ownDirective = false;
      }
    }
    return false;
  }
}
