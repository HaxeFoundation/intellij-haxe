package com.intellij.plugins.haxe.ide.annotator.semantics;

import com.intellij.lang.annotation.AnnotationHolder;
import com.intellij.lang.annotation.Annotator;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeBundle;
import com.intellij.plugins.haxe.ide.annotator.HaxeStandardAnnotation;
import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.lang.psi.impl.HaxeInactiveBody;
import com.intellij.plugins.haxe.metadata.psi.HaxeMeta;
import com.intellij.plugins.haxe.model.HaxeClassModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluator;
import com.intellij.plugins.haxe.model.evaluator.assign.AssignExplanation;
import com.intellij.plugins.haxe.model.evaluator.assign.HaxeAssignEvaluation;
import com.intellij.plugins.haxe.model.fixer.HaxeFixer;
import com.intellij.plugins.haxe.model.fixer.HaxeTypeTagChangeFixer;
import com.intellij.plugins.haxe.model.type.*;
import com.intellij.plugins.haxe.util.HaxePresentableUtil;
import com.intellij.psi.PsiComment;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.PsiTreeUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static com.intellij.plugins.haxe.lang.lexer.HaxeTokenTypeSets.CONDITIONAL_ERROR;
import static com.intellij.plugins.haxe.metadata.psi.HaxeMeta.NOT_NULL;
import static com.intellij.plugins.haxe.model.HaxeCompilerMetadata.OVERLOAD;
import static com.intellij.plugins.haxe.util.UsefulPsiTreeUtil.getTypeTagForMethodOrFunction;

public class HaxeReturnStatementAnnotator implements Annotator {
    @Override
    public void annotate(@NotNull PsiElement element, @NotNull AnnotationHolder holder) {
      if (AnnotatorUtil.shouldSkip(element)) return;

        if (element instanceof HaxeReturnStatement returnStatement) {
            checkReturnStatement(returnStatement, holder);
        }
        if (element instanceof HaxeMethod method) {
            checkForMissingReturnStatement(method, holder);
        }
    }

    private void checkForMissingReturnStatement(HaxeMethod method, @NotNull AnnotationHolder holder) {
        // skip interfaces  etc.
        if(method.getBody() == null) return;

        HaxeTypeTag typeTag = getTypeTagForMethodOrFunction(method);
        if(typeTag == null) return;

        ResultHolder typeTagType = HaxeTypeResolver.getTypeFromTypeTag(typeTag, method);
        if(typeTagType.isVoid()) return;

        // @:overload(function(..):xxx {}) expectes empty body and anything inside the boddy is considdered wrong.
        if(isInOverloadMetadata(method)) return;

        @NotNull PsiElement[] children = method.getBody().getChildren();
        boolean hasAllPathsCovered = hasReturnPathsCovered(children);

        if(!hasAllPathsCovered) {
            holder.newAnnotation(HighlightSeverity.ERROR, "Missing return statement")
                    .range(method.getBody().getLastChild())
                    .create();
        }

    }

    private boolean isInOverloadMetadata(HaxeMethod method) {
        if(method.getParent() instanceof HaxeCompiletimeMetaArg metaArg) {
            HaxeMeta haxeMeta = PsiTreeUtil.getParentOfType(method, HaxeMeta.class);
            return haxeMeta != null && haxeMeta.isType(OVERLOAD);
        }
        return false;
    }


    private void checkReturnStatement(HaxeReturnStatement returnStatement, @NotNull AnnotationHolder holder) {
        HaxePsiCompositeElement compositeElement = PsiTreeUtil.getParentOfType(returnStatement, HaxeMethod.class, HaxeFunctionLiteral.class);
        HaxeTypeTag typeTag = getTypeTagForMethodOrFunction(compositeElement);
        if(typeTag == null) return;


        ResultHolder expectedType = HaxeTypeResolver.getTypeFromTypeTag(typeTag, compositeElement);
        HaxeGenericResolver resolver = HaxeGenericResolverUtil.generateResolverFromScopeParents(returnStatement);
        resolver.setAssignHint(expectedType);

        ResultHolder returnedType = HaxeExpressionEvaluator.evaluate(returnStatement, resolver).result;

        boolean hasReturnValue = returnStatement.getChildren().length != 0;
        PsiElement highlightElement = hasReturnValue ? returnStatement.getChildren()[0] : returnStatement;

        if(expectedType.isVoid() && returnedType.getConstant() != null) {
            holder.newAnnotation(HighlightSeverity.ERROR,  HaxeBundle.message("haxe.semantic.incompatible.return.void",returnedType.getConstant().toString()))
                    .range(highlightElement)
                    .withFix(replaceReturnTypeFix(returnedType.toTypeString(), typeTag))
                    .create();
        }

        else {
            HaxeAssignEvaluation haxeAssignEvaluation = expectedType.canAssignEvaluation(returnedType);
            if(!haxeAssignEvaluation.result) {
                AssignExplanation messages = haxeAssignEvaluation.explanations;
                if(messages.hasMissingMembers() || messages.hasWrongTypeMembers()) {
                    if(messages.hasMissingMembers()) {
                        HaxeStandardAnnotation.typeMismatchMissingMembers(holder, returnStatement, messages)
                                .create();
                    }
                    if(messages.hasWrongTypeMembers()) {
                        HaxeStandardAnnotation.addTypeMismatchWrongTypeMembersAnnotations(holder, returnStatement, messages);
                    }
                }
                else {
                    String message = HaxeBundle.message("haxe.semantic.incompatible.type.0.should.be.1",
                            returnedType.toPresentationString(),
                            expectedType.toPresentationString());

                    holder.newAnnotation(HighlightSeverity.ERROR, message)
                            .range(highlightElement)
                            .withFix(replaceReturnTypeFix(returnedType.toTypeString(), typeTag))
                            .create();
                }

            }

            else if (returnedType.getConstant() instanceof HaxeNull) {
                if (!expectedType.isNullWrappedType()) {
                    SpecificHaxeClassReference classType = expectedType.getClassType();
                    if (classType != null) {
                        HaxeClassModel model = classType.getHaxeClassModel();
                        if (model != null) {

                            String message;
                            String typeName = expectedType.toTypeString();
                            if(expectedType.isTypeParameterWithConstraints()) {
                                HaxeClassModel haxeClassModel = expectedType.getClassType().getHaxeClassModel();
                                if(haxeClassModel != null) {
                                    typeName = haxeClassModel.getName();
                                }
                            }

                            if (model.isAbstractType() && model.hasCompileTimeMeta(NOT_NULL)) {
                                message = HaxeBundle.message("haxe.semantic.incompatible.type.null.warning",
                                        expectedType.toPresentationString());
                            }else {
                                message = HaxeBundle.message("haxe.semantic.incompatible.type.null.wrap", typeName);
                            }
                            String nullWrapped = HaxePresentableUtil.asNullable(typeName);
                            holder.newAnnotation(HighlightSeverity.WEAK_WARNING, message)
                                    .range(highlightElement)
                                    .withFix(replaceReturnTypeFix(nullWrapped, typeTag))
                                    .create();
                        }
                    }
                }
            }
        }

    }

    private static @NotNull HaxeFixer replaceReturnTypeFix(String type, HaxeTypeTag typeTag) {
        return new HaxeTypeTagChangeFixer(HaxeBundle.message("haxe.quickfix.replace.return.type.with", type), typeTag, type);
    }


    private static boolean hasReturnPathsCovered(@NotNull PsiElement[] children) {
        boolean hasReturnPaths = false;
        for (PsiElement child : children) {
            // TODO mlo: would this work if we only check last statement ?
            // would have to make sure last element is not comment,conditional compilation or something like that

            if(child instanceof HaxeCatchStatement) continue;  // handled by try statement logic
            if(child instanceof PsiComment comment) {
                if(comment.getTokenType() == CONDITIONAL_ERROR) {
                    hasReturnPaths = true;
                }
            } else {
                hasReturnPaths = hasReturnPathsCovered(child);
            }
        }
        return hasReturnPaths;
    }

    private static boolean hasReturnPathsCovered(@Nullable PsiElement child) {
        // blocks to check
        // if else, switch-case, try-catch, for-loop, while-loop, block/scope

        if(child == null) return true;

        if(child instanceof HaxeIfStatement ifStatement) {
            HaxeGuardedStatement guardedStatement = ifStatement.getGuardedStatement();
            HaxeElseStatement elseStatement = ifStatement.getElseStatement();

            if (guardedStatement == null || !hasReturnPathsCovered(guardedStatement.getChildren())) {
                return false;
            }
            if (elseStatement == null || !hasReturnPathsCovered(elseStatement.getChildren())) {
                return false;
            }

            return true;
        }
        if(child instanceof HaxeSwitchStatement switchStatement) {
            boolean isEnumSwitch = isSwitchOnEnum(switchStatement);
            boolean hasDefault = false;
            HaxeSwitchBlock switchBlock = switchStatement.getSwitchBlock();
            if(switchBlock!= null) {
                boolean allCasesHaveReturn = true;
                List<HaxeSwitchCase> switchCaseList = switchBlock.getSwitchCaseList();
                for (HaxeSwitchCase haxeSwitchCase : switchCaseList) {
                    if(haxeSwitchCase instanceof HaxeDefaultCase) {
                        hasDefault = true;
                    }else {
                        // check if we got cases with capture variables that cover remaining cases.
                        List<HaxeSwitchCaseExpr> switchCaseExprList = haxeSwitchCase.getSwitchCaseExprList();
                        if(!switchCaseExprList.isEmpty()) {
                            HaxeSwitchCaseExpr first = switchCaseExprList.getFirst();
                            PsiElement firstChild = first.getFirstChild();
                            if (firstChild instanceof HaxeEnumExtractedValue) {
                                hasDefault = true;
                            } else if (firstChild instanceof HaxeSwitchCaseCaptureVar) {
                                hasDefault = true;
                            }
                        }
                    }
                    HaxeSwitchCaseBlock switchCaseBlock = haxeSwitchCase.getSwitchCaseBlock();
                    if(switchCaseBlock != null) {
                        allCasesHaveReturn = allCasesHaveReturn && hasReturnPathsCovered(switchCaseBlock.getChildren());
                    }
                }
                // if not enum  then a default block is necessary to cover all cases
                if(!isEnumSwitch && !hasDefault) {
                    return false;
                }
                return allCasesHaveReturn;
            }
            return false;
        }
        if(child instanceof HaxeTryStatement tryStatement) {
            boolean returnPathsCovered = hasReturnPathsCovered(tryStatement.getChildren());
            List<HaxeCatchStatement> catchStatements = tryStatement.getCatchStatementList();
            for (HaxeCatchStatement catchStatement : catchStatements) {
                returnPathsCovered = returnPathsCovered && hasReturnPathsCovered(catchStatement.getChildren());
            }
            return returnPathsCovered;
        }

        if (child instanceof HaxeWhileStatement loop) {
            HaxeDoWhileBody body = loop.getBody();
            if(body == null) return false;
            if(isAlwaysTrue(loop.getGuard())) return !containsOwnBreak(body);
            return loop instanceof HaxeDoWhileStatement && hasReturnPathsCovered(body.getChildren());
        }
        if(child instanceof HaxeBlockStatement blockStatement) {
            return hasReturnPathsCovered(blockStatement.getChildren());
        }

        if(child instanceof HaxeReturnStatement) {
            return true;
        }
        if(child instanceof HaxeThrowStatement) {
            return true;
        }
        // ignore comments
        if(child instanceof PsiComment) return true;

        return false;
    }

    private static boolean isAlwaysTrue(@Nullable HaxeExpression guard) {
        return guard != null && guard.textMatches("true");
    }

    private static boolean containsOwnBreak(@NotNull PsiElement element) {
        for (PsiElement child : element.getChildren()) {
            if(child instanceof HaxeBreakStatement) return true;
            if(child instanceof HaxeWhileStatement || child instanceof HaxeForStatement) continue;
            if(child instanceof HaxeMacroStatement || child instanceof HaxeMacroValueExpression) continue;
            if(child instanceof HaxeInactiveBody) continue;
            if(containsOwnBreak(child)) return true;
        }
        return false;
    }

    private static boolean isSwitchOnEnum(HaxeSwitchStatement switchStatement) {
        HaxeExpression expression = switchStatement.getExpression();
        if (expression == null) {
            // Incomplete switch (no scrutinee yet).
            return false;
        }
        ResultHolder switchType = HaxeExpressionEvaluator.evaluate(expression).result;
        if(switchType.getClassType() != null) {
            SpecificTypeReference specificTypeReference = switchType.getClassType().fullyResolveTypeDefAndUnwrapNullTypeReference();
            switchType = specificTypeReference.createHolder();
        }
        return switchType.isEnum();
    }


}
