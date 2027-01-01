package com.intellij.plugins.haxe.lang.psi.impl;

import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.model.HaxeBaseMemberModel;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.HaxeMethodModel;
import com.intellij.plugins.haxe.model.HaxeParameterModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.type.ResultHolder;
import com.intellij.plugins.haxe.model.type.SpecificHaxeClassReference;
import com.intellij.plugins.haxe.model.type.SpecificTypeReference;
import com.intellij.plugins.haxe.util.HaxeResolveUtil;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiReference;
import com.intellij.psi.ResolveState;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import static com.intellij.plugins.haxe.model.type.SpecificTypeReference.CLASS;
import static com.intellij.plugins.haxe.model.type.SpecificTypeReference.ENUM;

public class HaxeReferenceUtil {

    private final static Pattern qNamePattern = Pattern.compile("([^<>:()\\[\\]])+(\\.[^<>:()\\[\\]]+)+");

    public static boolean isStaticExtension(HaxeReferenceExpression referenceExpression) {
                PsiElement method = referenceExpression.resolve();
                if (method instanceof HaxeMethodDeclaration haxeMethod) {
                    // a few fast checks before we dive into using imports
                    if (!haxeMethod.isStatic()) return false; // only static methods can be extensions (compiler: Cannot access static field XXX from a class instance)
                    if (haxeMethod.getParameterList().isEmpty()) return false; // must have minimum 1 parameter
                    PsiElement ChainBeforeMethod = referenceExpression.getChildren()[0];
                    if (ChainBeforeMethod instanceof HaxeIdentifier) return false; // not chain, got method identifier

                    // check the important part, was this reference imported with using statement (or one of the compiler included using refs)
                    if (ChainBeforeMethod instanceof HaxeReferenceExpressionImpl parentReferenceExpression) {
                        PsiElement caller = parentReferenceExpression.resolve();

                        // if alias then resolve the alias reference before performing ref checks
                        if (caller instanceof HaxeImportAlias alias) {
                            if (alias.getParent() instanceof HaxeImportStatement importStatement) {
                                caller = importStatement.getReferenceExpression().resolve();
                            }
                        }
                        if (caller == method) return false; // probably a function bind or similar

                        ResultHolder callerType = HaxeExpressionEvaluator.evaluateWithRecursionGuard(parentReferenceExpression).result;

                        SpecificHaxeClassReference classType = callerType.getClassType();
                        if (classType != null && !classType.isUnknown()) {
                            HaxeClass haxeClass = classType.getHaxeClass();
                            // checking if references starts with a class references.
                            // staticExtensions are allowed on classes (if parameter is Class<T>/Enum<T>)
                            boolean callieIsAClass = haxeClass != null && caller == haxeClass && parentReferenceExpression.isClassOrAliasReferenceOf(haxeClass);

                            HaxeClassModel haxeClassModel = classType.getHaxeClassModel();
                            if(haxeClassModel  != null) {

                                // check if callie has @:using
                                List<HaxeMethodModel> extensionMethodsFromMeta = haxeClassModel.getExtensionMethodsFromMeta(parentReferenceExpression);
                                Optional<HaxeMethodModel> extensionMethodFromMeta = extensionMethodsFromMeta.stream()
                                        .filter(model -> model.getBasePsi() == haxeMethod).findFirst();

                                if(extensionMethodFromMeta.isPresent()) {
                                    HaxeMethodModel extModel = extensionMethodFromMeta.get();
                                    List<HaxeParameterModel> parameters = extModel.getParameters();
                                    if(!parameters.isEmpty()) {
                                        // Extension methods on Class references is allowed but param type must be Class<T>.
                                        // we check this here so we don't accidentally treat a static method as a static extension.
                                        if (callieIsAClass) {
                                            ResultHolder type = parameters.getFirst().getType();
                                            SpecificHaxeClassReference paramClass = type.getClassType();
                                            if (paramClass != null) {
                                                return paramClass.isEnumClass() || paramClass.isClass();
                                            }
                                        }else {
                                            return true;
                                        }
                                    }
                                }

                                // looks like abstracts statics are extension methods by default ? (TODO verify)
                                if( !callieIsAClass  && haxeMethod.getContainingClass()!= null) {
                                    if(haxeMethod.getContainingClass() instanceof HaxeAbstractTypeDeclaration ){
                                        return true;
                                    }
                                }

                                // make sure  there's no method on callie type with the same name
                                HaxeBaseMemberModel member = haxeClassModel.getMember(haxeMethod.getName(), null);
                                if (member != null) return false;
                            }
                        }

                        boolean defaultExtension = HaxeResolveUtil.isDefaultExtension(haxeMethod);
                        if(defaultExtension) return true;

                        boolean inUsingImports = HaxeResolveUtil.isInUsingImports(referenceExpression, haxeMethod);
                        if(inUsingImports) return true;

                        if(callerType.isUnknown()) return false;

                        return !(caller instanceof HaxeClass || caller instanceof HaxeImportAlias);
                    }else {
                        return true;
                    }
                }
        return false;
    }

    public static boolean isStaticExtension(HaxeCallExpression callExpression) {
        PsiReference referenceChain = callExpression.getFirstChild().getReference();
        if (referenceChain instanceof HaxeReferenceExpression referenceExpression) {
            return isStaticExtension(referenceExpression);
        }
        return false;
    }

    public static boolean isCaptureVar(HaxeReferenceExpression expression) {
        // NOTE! do not try use to use resolve() here, it will be extremely slow

        // ignore any function call
        if(expression.getParent() instanceof HaxeCallExpression) return false;

        // search outside switch for references
        HaxeSwitchStatement switchStatement = PsiTreeUtil.getParentOfType(expression, HaxeSwitchStatement.class);
        if(switchStatement == null) return false;

        // if no other declaration of that name is visible then this is a capture var
        return !namesVisibleAt(switchStatement).contains(expression.getText());
    }

    /**
     * The names of every component declared in the scopes enclosing the
     * switch. The result depends on the switch statement alone and is
     * needed for every reference in every case pattern, so it is cached on
     * the statement until the next PSI change.
     */
    private static Set<String> namesVisibleAt(HaxeSwitchStatement switchStatement) {
        return CachedValuesManager.getCachedValue(switchStatement, () ->
            CachedValueProvider.Result.create(collectNamesVisibleAt(switchStatement), PsiModificationTracker.MODIFICATION_COUNT));
    }

    private static Set<String> collectNamesVisibleAt(HaxeSwitchStatement switchStatement) {
        Set<HaxeComponentName> components = new HashSet<>();
        PsiTreeUtil.treeWalkUp(new ComponentNameScopeProcessor(components), switchStatement, null, new ResolveState());
        Set<String> names = new HashSet<>();
        for (HaxeComponentName component : components) {
            HaxeIdentifier identifier = component.getIdentifier();
            if (identifier != null) names.add(identifier.getText());
        }
        return names;
    }


    public static ResultHolder wrapTypeInClassOrEnum(PsiElement element, HaxeClass haxeClass) {
        // wrap in Class<> or Enum<>
        ResultHolder[] openParameters = haxeClass.getModel().getGenericParams().stream()
                .map(parameter -> SpecificTypeReference.getUnknown(element).createHolder())
                .toArray(ResultHolder[]::new);
        SpecificHaxeClassReference originalClass = SpecificHaxeClassReference.withGenerics(haxeClass.getModel().getReference(), openParameters);
        SpecificHaxeClassReference wrappedClass =
                SpecificHaxeClassReference.getStdClass(haxeClass.isEnum() ? ENUM : CLASS, element,
                        new ResultHolder[]{new ResultHolder(originalClass)});
        return wrappedClass.createHolder();
    }

    public static boolean isExtractorMatchReference(@NotNull PsiElement element) {
        if(element.getParent() instanceof HaxeSwitchCaseExpr switchCaseExpr) {
            HaxeExtractorMatchExpression extractorExpression = PsiTreeUtil.getParentOfType(element, HaxeExtractorMatchExpression.class);
            if (extractorExpression != null) {
                return extractorExpression.getMatch() == switchCaseExpr;
            }
        }
        return false;
    }

    public static boolean canBeQname(@NotNull HaxeReference reference) {
            PsiElement firstChild = reference.getFirstChild();
            // before attempting a Qname lookup, make sure reference does not contain callExpression, parenthesizedExpression
            // or other stuff that is not part of a Qname (it should only contain  reference, identifier or token)
            while (firstChild instanceof HaxeReference
                   || firstChild instanceof HaxeIdentifier
                   || firstChild instanceof HaxePsiToken
            ) {
                if (firstChild instanceof HaxeCallExpression) break;
                if (firstChild instanceof HaxeParenthesizedExpressionReference) break;
                if (firstChild instanceof HaxeNewExpression) break;

                firstChild = firstChild.getFirstChild();

                if (firstChild == null) {
                    return true;
                }
            }
        return false;
    }

    public static boolean textCanBeQname(@NotNull String text) {
        return qNamePattern.matcher(text).matches();
    }

    /**
     *  Both Types/classes and Modules must start with a capital letter, if they dont the compiler wont resovle them
     *  We use this feature to optimize resolver performance and skip Qname lookup for references that cant be types/modules
     * @param text
     * @return
     */
    public static boolean textCanBeRefOfClassOrModule(@NotNull String text) {
        int indexOfDot = text.lastIndexOf(".");
        if(indexOfDot == -1) return true;
        char firstCharOfWord = text.charAt(indexOfDot + 1);
        return Character.isUpperCase(firstCharOfWord);
    }

}
