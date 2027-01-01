package com.intellij.plugins.haxe.ide.inspections.resolve;

import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.ide.annotator.semantics.AnnotatorUtil;
import com.intellij.plugins.haxe.lang.lexer.HaxeTokenTypes;
import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.metadata.psi.HaxeMeta;
import com.intellij.plugins.haxe.metadata.psi.HaxeMetadataCompileTimeMeta;
import com.intellij.plugins.haxe.metadata.psi.impl.HaxeMetadataTypeName;
import com.intellij.plugins.haxe.model.HaxeAbstractClassModel;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.HaxeFileModel;
import com.intellij.plugins.haxe.model.HaxeGenericParamModel;
import com.intellij.plugins.haxe.model.HaxeMethodModel;
import com.intellij.plugins.haxe.model.HaxeProjectModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionUsageUtil;
import com.intellij.plugins.haxe.model.type.ResultHolder;
import com.intellij.plugins.haxe.model.type.SpecificHaxeClassReference;
import com.intellij.plugins.haxe.model.type.SpecificTypeReference;
import com.intellij.plugins.haxe.util.HaxeResolveUtil;
import com.intellij.plugins.haxe.util.UsefulPsiTreeUtil;
import com.intellij.plugins.haxe.v2.buildtools.context.HaxeGlobalBuildMacros;
import com.intellij.plugins.haxe.v2.compiler.settings.HaxeCompilerSettings;
import com.intellij.plugins.haxe.v2.testing.HaxeTestFrameworks;
import com.intellij.psi.PsiDirectory;
import com.intellij.psi.PsiDirectoryContainer;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.tree.IElementType;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.regex.Pattern;

final class HaxeUncheckedNames {

  private static final List<HaxeMetadataTypeName> META_NAMING_DECLARATIONS = List.of(
    HaxeMeta.ACCESS, HaxeMeta.ALLOW, HaxeMeta.AUTO_BUILD, HaxeMeta.BUILD, HaxeMeta.FORWARD, HaxeMeta.FORWARD_STATICS,
    HaxeMeta.GENERIC_BUILD, HaxeMeta.OVERLOAD, HaxeMeta.USING);

  private static final List<HaxeMetadataTypeName> META_CALLING_MACROS = List.of(HaxeMeta.AUTO_BUILD, HaxeMeta.BUILD, HaxeMeta.GENERIC_BUILD);

  private static final int MAX_CONSTRAINTS = 20;

  private HaxeUncheckedNames() {
  }

  static boolean contains(@NotNull HaxeReferenceExpression reference) {
    return isInUntypedCode(reference)
           || isMemberOfOpenValue(reference)
           || namesMacroModule(reference)
           || mayBeEnumValueOfUnknownParameter(reference);
  }

  private static boolean mayBeEnumValueOfUnknownParameter(@NotNull HaxeReferenceExpression reference) {
    return receiverOf(reference) == null
           && StringUtil.isCapitalized(reference.getText())
           && reference.getParent() instanceof HaxeCallExpressionList arguments
           && arguments.getParent() instanceof HaxeCallExpression call
           && call.getExpression() instanceof HaxeReferenceExpression function
           && hasUnknownParameters(function);
  }

  private static boolean hasUnknownParameters(@NotNull HaxeReferenceExpression function) {
    PsiElement target = function.resolve();
    if (target == null) return !contains(function);
    HaxeClass declaringClass = PsiTreeUtil.getParentOfType(target, HaxeClass.class);
    return declaringClass != null
           && AnnotatorUtil.hasMacroForCodeGeneration(declaringClass.getModel())
           && HaxeExpressionEvaluator.evaluate(function, null).result.isDynamic();
  }

  static boolean isMetadataText(@NotNull PsiElement element) {
    HaxeMetadataCompileTimeMeta meta = PsiTreeUtil.getParentOfType(element, HaxeMetadataCompileTimeMeta.class);
    return meta != null && META_NAMING_DECLARATIONS.stream().noneMatch(meta::isType);
  }

  private static boolean namesMacroModule(@NotNull HaxeReferenceExpression reference) {
    HaxeMetadataCompileTimeMeta meta = PsiTreeUtil.getParentOfType(reference, HaxeMetadataCompileTimeMeta.class);
    if (meta == null || META_CALLING_MACROS.stream().noneMatch(meta::isType)) return false;
    HaxeProjectModel project = HaxeProjectModel.fromElement(reference);
    for (HaxeExpression name = reference; name != null; name = name instanceof HaxeReferenceExpression part ? receiverOf(part) : null) {
      String text = name.getText();
      String packageName = text.contains(".") ? StringUtil.getPackageName(text) : HaxeResolveUtil.getPackageName(reference.getContainingFile());
      HaxeFileModel module = project.findModule(packageName, StringUtil.getShortName(text));
      if (module != null) return name == reference || declares(module.getFile(), reference.getReferenceName());
    }
    return false;
  }

  private static boolean declares(@NotNull PsiFile file, @Nullable String name) {
    return name != null
           && Pattern.compile("\\b(?:function|class|abstract|interface|enum|typedef)\\s+" + Pattern.quote(name) + "\\b").matcher(file.getText()).find();
  }

  static boolean mayBeGenerated(@NotNull HaxeReferenceExpression reference) {
    if (HaxeCompilerSettings.getInstance(reference.getProject()).isCompilerIdeFeaturesEnabled()) return false;
    HaxeClass enclosing = PsiTreeUtil.getParentOfType(reference, HaxeClass.class);
    if (enclosing != null && HaxeGlobalBuildMacros.isRunByBuild(enclosing)) return true;
    HaxeExpression receiver = receiverOf(reference);
    HaxeClass target = receiver == null ? classWithImplicitMember(reference) : classOf(receiver);
    return target != null
           && (AnnotatorUtil.hasMacroForCodeGeneration(target.getModel()) || AnnotatorUtil.inheritsFromMacroBuiltClass(target.getModel()));
  }

  @Nullable
  private static HaxeClass classOf(@NotNull HaxeExpression receiver) {
    ResultHolder type = HaxeExpressionEvaluator.evaluate(receiver, null).result;
    SpecificHaxeClassReference classType = type == null ? null : type.getClassType();
    HaxeResolveResult resolved = receiver instanceof HaxeReferenceExpression reference ? reference.resolveHaxeClass() : null;
    if (resolved != null && resolved.getHaxeClass() != null && (classType == null || !classType.isNullType())) {
      return behindConstraint(resolved.getHaxeClass());
    }
    if (classType == null || !(classType.fullyResolveTypeDefAndUnwrapNullTypeReference() instanceof SpecificHaxeClassReference named)) return null;
    return behindConstraint(named.getHaxeClass());
  }

  @Nullable
  private static HaxeClass behindConstraint(@Nullable HaxeClass type) {
    if (type == null || !(type.getModel() instanceof HaxeGenericParamModel typeParameter)) return type;
    return constraintOf(typeParameter) instanceof SpecificHaxeClassReference constraint ? constraint.getHaxeClass() : type;
  }

  @Nullable
  private static HaxeClass classWithImplicitMember(@NotNull HaxeReferenceExpression reference) {
    if (PsiTreeUtil.getParentOfType(reference, HaxeType.class, HaxeMetadataCompileTimeMeta.class) != null) return null;
    HaxeClass enclosing = PsiTreeUtil.getParentOfType(reference, HaxeClass.class);
    while (enclosing instanceof HaxeObjectLiteral) {
      enclosing = PsiTreeUtil.getParentOfType(enclosing, HaxeClass.class);
    }
    return enclosing == null || HaxeTestFrameworks.isTestClass(enclosing) ? null : enclosing;
  }

  private static boolean isInUntypedCode(@NotNull PsiElement element) {
    for (PsiElement current = element; current != null && !(current instanceof PsiFile); current = current.getParent()) {
      PsiElement previous = UsefulPsiTreeUtil.getPrevSiblingSkipWhiteSpacesAndComments(current);
      if (previous == null) continue;
      IElementType type = previous.getNode().getElementType();
      if (type == HaxeTokenTypes.KUNTYPED || type == HaxeTokenTypes.UNTYPED_KEYWORD) return true;
    }
    return false;
  }

  private static boolean isMemberOfOpenValue(@NotNull HaxeReferenceExpression reference) {
    if (PsiTreeUtil.getParentOfType(reference, HaxeType.class) != null) return false;
    HaxeExpression receiver = receiverOf(reference);
    if (receiver == null || receiver instanceof HaxeSuperExpression) return false;

    HaxeExpression named = receiver instanceof HaxeCallExpression call ? call.getExpression() : receiver;
    if (named instanceof HaxeReferenceExpression namedReference) {
      PsiElement target = namedReference.resolve();
      if (target == null) return contains(namedReference) || mayBeGenerated(namedReference);
      if (named == receiver && isTypeOrPackage(target)) return false;
    }
    ResultHolder result = HaxeExpressionEvaluator.evaluate(receiver, null).result;
    if (result == null || result.isUnknown()) return true;
    SpecificHaxeClassReference classType = result.getClassType();
    SpecificTypeReference type = classType == null ? result.getType() : classType.fullyResolveTypeDefAndUnwrapNullTypeReference();
    if (isOpen(type)) return true;
    if (!HaxeExpressionUsageUtil.isOpenTypeParameter(type, reference)) return false;
    SpecificTypeReference constraint = type instanceof SpecificHaxeClassReference typeParameter ? constraintOf(typeParameter.getHaxeClassModel()) : null;
    return constraint == null || isOpen(constraint);
  }

  private static boolean isOpen(@NotNull SpecificTypeReference type) {
    return type.isUnknown() || type.isDynamic() || forwardsDynamic(type) || answersAnyName(type);
  }

  @Nullable
  private static SpecificTypeReference constraintOf(@Nullable HaxeClassModel typeParameter) {
    HaxeClassModel current = typeParameter;
    for (int depth = 0; depth < MAX_CONSTRAINTS && current instanceof HaxeGenericParamModel parameter; depth++) {
      ResultHolder constraint = parameter.getConstraint(null);
      if (constraint == null) return null;
      SpecificTypeReference type = constraint.getClassType() == null
                                   ? constraint.getType()
                                   : constraint.getClassType().fullyResolveTypeDefAndUnwrapNullTypeReference();
      if (!type.isTypeParameter()) return type;
      current = type instanceof SpecificHaxeClassReference next ? next.getHaxeClassModel() : null;
    }
    return null;
  }

  private static boolean answersAnyName(@NotNull SpecificTypeReference type) {
    return type instanceof SpecificHaxeClassReference reference
           && reference.getHaxeClassModel() instanceof HaxeAbstractClassModel model
           && model.getMethodsSelf(null).stream().anyMatch(HaxeMethodModel::isFieldAccessor);
  }

  private static boolean forwardsDynamic(@NotNull SpecificTypeReference type) {
    if (!(type instanceof SpecificHaxeClassReference reference)
        || !(reference.getHaxeClassModel() instanceof HaxeAbstractClassModel model)
        || !model.hasForwards()) {
      return false;
    }
    SpecificTypeReference underlying = model.getUnderlyingType();
    if (underlying instanceof SpecificHaxeClassReference underlyingClass) {
      underlying = underlyingClass.fullyResolveTypeDefAndUnwrapNullTypeReference();
    }
    return underlying != null && underlying.isDynamic();
  }

  @Nullable
  private static HaxeExpression receiverOf(@NotNull HaxeReferenceExpression reference) {
    PsiElement first = UsefulPsiTreeUtil.getFirstChildSkipWhiteSpacesAndComments(reference);
    return first instanceof HaxeExpression expression ? expression : null;
  }

  private static boolean isTypeOrPackage(@NotNull PsiElement target) {
    PsiElement declaration = target instanceof HaxeComponentName ? target.getParent() : target;
    return declaration instanceof HaxeClass
           || declaration instanceof HaxeModule
           || declaration instanceof PsiFile
           || declaration instanceof PsiDirectory
           || declaration instanceof PsiDirectoryContainer;
  }
}
