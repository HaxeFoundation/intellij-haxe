/*
 * Copyright 2000-2013 JetBrains s.r.o.
 * Copyright 2014-2015 AS3Boyan
 * Copyright 2014-2014 Elias Ku
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.intellij.plugins.haxe.model.type;

import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.plugins.haxe.model.HaxeMethodModel;
import com.intellij.plugins.haxe.model.HaxeParameterModel;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluatorContext;
import com.intellij.plugins.haxe.model.evaluator.assign.HaxeTypeCompatible;
import com.intellij.psi.PsiElement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class HaxeOperatorResolver {
  static public SpecificTypeReference getBinaryOperatorResult(
    PsiElement elementContext,
    SpecificTypeReference left,
    SpecificTypeReference right,
    HaxeOperator operatorPsi,
    HaxeExpressionEvaluatorContext context
  ) {

    SpecificTypeReference result = null;
    String operator = operatorPsi.getText();

    // while normal abstracts should not be resolved to underlying type, there's an exception for Null<T>
    // in this case we just "unwrap"  without trying to resolve

    if (left instanceof SpecificHaxeClassReference classReference && (classReference.isTypeDef()|| classReference.isNullType() )) {
      SpecificTypeReference resolved = classReference.fullyResolveTypeDefAndUnwrapNullTypeReference();
      if (resolved != null) left = resolved;
    }
    if (right instanceof SpecificHaxeClassReference classReference && (classReference.isTypeDef()|| classReference.isNullType() )) {
      SpecificTypeReference resolved = classReference.fullyResolveTypeDefAndUnwrapNullTypeReference();
      if (resolved != null) right = resolved;
    }

    SpecificHaxeClassReference intRef = SpecificHaxeClassReference.getInt(elementContext);
    SpecificHaxeClassReference boolRef = SpecificHaxeClassReference.getBool(elementContext);

    boolean canAssignLeftToInt = HaxeTypeCompatible.canAssignToFromReference(intRef, left);
    boolean canAssignRightToInt = HaxeTypeCompatible.canAssignToFromReference(intRef, right);

    boolean canAssignLeftToBool = HaxeTypeCompatible.canAssignToFromReference(boolRef, left);
    boolean canAssignRightToBool = HaxeTypeCompatible.canAssignToFromReference(boolRef, right);

    if(left.isDynamic() || right.isDynamic()) {
      //Dynamic does not have any implicit or direct casts but the compiler has a set of rules  that determine the type
      // https://github.com/HaxeFoundation/haxe/blob/56b69a96d91011311d9965a1737d55b8789ff6f3/src/typing/operators.ml#L194
      return handleOperatorForDynamic(left, right, operator,  elementContext);
    }


    if (left.isNumeric() || right.isNumeric()) {
      if (operator.equals("+")
          || operator.equals("-")
          || operator.equals("*")
          || operator.equals("%")) {
        // unify should handle any abstracts with to/from  if combined with number
        result = HaxeTypeUnifier.unify(left, right, context.root);
      }

      if (operator.equals("/")) result = SpecificHaxeClassReference.getFloat( elementContext);
    }

    // avoid marking Enum Patterns as errors (EnumValue.match accepts these inputs)
    boolean bothAreEnumValues = left.isEnumValue() && right.isEnumValue();
    if(isInEnumValueMatchCallExpression(context.root)) {
      if (bothAreEnumValues &&  operator.equals("|")) {
        return SpecificHaxeClassReference.getDynamic(elementContext);
      }
    }

    if (canAssignLeftToInt && canAssignRightToInt) {
      if (operator.equals("<<")
      || operator.equals(">>")
      || operator.equals(">>>")
      || operator.equals("&")
      || operator.equals("|")
      || operator.equals("^")) {
        result =  SpecificHaxeClassReference.getInt(elementContext);
      }
    }

    if (operator.equals("+")) {
      if (left.toStringWithoutConstant().equals("String") || right.toStringWithoutConstant().equals("String")) {
        return SpecificHaxeClassReference.getString(elementContext);
      }
    }

    if (operator.equals("==") || operator.equals("!=")) {
        result =  SpecificHaxeClassReference.getBool(elementContext);
    }

    if (operator.equals("<") || operator.equals("<=") ||
      operator.equals(">") || operator.equals(">=")) {
      if ((left.isNumeric() && right.isNumeric() )
          || left.isString() && right.isString()) {
        result = SpecificHaxeClassReference.getBool(elementContext);
      }else {
        result = SpecificHaxeClassReference.getUnknown(elementContext);
      }
    }

    if (operator.equals("&&") || operator.equals("||")) {
      if (canAssignLeftToBool && canAssignRightToBool) {
        result = SpecificHaxeClassReference.getBool(elementContext);
      }else {
        result = SpecificHaxeClassReference.getUnknown(elementContext);
      }
    }

    if (operator.equals("??")) {
      result = HaxeTypeUnifier.unify(left, right, context.root);
    }

    // check overloads
    SpecificTypeReference overloadResult = checkOverloads(left, right, operatorPsi);
    // if overload matched use result
    if (overloadResult != null) {
      result = overloadResult;
    }


    if (left.getConstant() != null && right.getConstant() != null) {
      if (operator.equals("&&")) {
        if(left.getConstant() instanceof  HaxeNull) {
          result = result.withConstantValue(right.getConstant());
        }else {
          result = result.withConstantValue(left.getConstant());
        }
      }else {
        if (result != null) {
          result = result.withConstantValue(HaxeTypeLiteralsUtils.applyBinOperator(left.getConstant(), right.getConstant(), operator));
        }
      }
    }

    return result != null ? result : SpecificHaxeClassReference.getUnknown(elementContext);
  }



  private static boolean isInEnumValueMatchCallExpression(PsiElement root) {
    if(root.getParent() instanceof HaxeCallExpressionList list) {
      if(list.getParent() instanceof HaxeCallExpression callExpression) {
        if (callExpression.getExpression() instanceof HaxeReferenceExpression reference) {
          PsiElement resolve = reference.resolve();
          if(resolve instanceof HaxeMethodDeclaration declaration) {
            HaxeMethodModel model = declaration.getModel();
            String fullName = model.getFullName();
            if(fullName.equals("EnumValue.match")) {
              return true;
            }
          }
        }
      }
    }
    return false;
  }

  private static SpecificTypeReference checkOverloads(SpecificTypeReference type1,
                                                    SpecificTypeReference type2,
                                                      HaxeOperator operator) {
    List<HaxeMethodModel> overloads = new ArrayList<>();
    if (type1 instanceof  SpecificHaxeClassReference classReference) {
      overloads.addAll(classReference.getOperatorOverloads(operator));
    }
    if (type2 instanceof  SpecificHaxeClassReference classReference) {
      overloads.addAll(classReference.getOperatorOverloads(operator));
    }
    // TODO we can have multiple overloads that are applicable but we neeed to chose the one that is the most specific
    // ex. int can be cast to float and used as a float arg, but if we have  both a float and int overload we should pick int.
    overloads = sortByMostSpecificType(overloads, type1, type2);
      for (HaxeMethodModel overload : overloads) {
        // non-static methods takes 1 arg "this" is left, parameter is right
        if (overload.getParameters().size() == 1) {
          HaxeParameterModel param = overload.getParameters().getFirst();
          boolean rightMatches = param.getType().canAssign(type2.createHolder());
          if (rightMatches) {
            return overload.getReturnType(null).getType();
          }
          // static methods takes 2 args (Left operator Right)
        }else if (overload.getParameters().size() == 2){
          HaxeParameterModel leftParam = overload.getParameters().get(0);
          HaxeParameterModel rightParam = overload.getParameters().get(1);
          boolean leftMatches = leftParam.getType().canAssign(type1.createHolder());
          boolean rightMatches = rightParam.getType().canAssign(type2.createHolder());
          if (leftMatches && rightMatches) {
            return  overload.getReturnType(null).getType();
          }
        }
      }
    return null;
  }

  private static List<HaxeMethodModel> sortByMostSpecificType(List<HaxeMethodModel> overloads,
                                                              SpecificTypeReference type1,
                                                              SpecificTypeReference type2) {
    //TODO mlo: implement properly
    //This is not really sorted by Most Specific type, it just looks for exact type match and move those to top of list.
    //hopefully this will work in most cases
    return overloads.stream().sorted(compareParam(type1, 0).thenComparing(compareParam(type2, 1))).toList();
  }

  private static  Comparator<HaxeMethodModel> compareParam(SpecificTypeReference param, int paramIndex) {
    return  (modelA, modelB) -> {

      boolean singleArgA = modelA.getParameters().size() == 1;
      boolean singleArgB = modelB.getParameters().size() == 1;
      if (singleArgA && singleArgB) {
        return 0;// both have 1 argument overloads, so "first" argument is "this" and therefore the correct type.
      }else if (singleArgA) {
        return -1;
      }else if (singleArgB) {
        return 1;
      }

      ResultHolder typeA = modelA.getParameters().get(paramIndex).getType();
      ResultHolder typeB = modelB.getParameters().get(paramIndex).getType();

      // if model A matches but model B  does not, move A upwards
      if (typeA.getType().isSameType(param) && !typeB.getType().isSameType(param)) {
        return -1;
      }
      // if model A does not matches while model B  does, move B upwards
      else if (!typeA.getType().isSameType(param) && typeB.getType().isSameType(param)) {
        return 1;
      }else {
        // both either matches or both does not match param
        return 0;
      }
    };
  }

  ///  Result Type | When
  ///  -- | --
  ///  Dynamic | + with Dynamic (except string concatenation)
  ///  String | + where either side is String
  ///  Float | -, *, /, % involving Dynamic
  ///  Int | Bitwise operators involving Dynamic
  ///  Bool | Comparisons and boolean operators
  private static SpecificTypeReference handleOperatorForDynamic(SpecificTypeReference left, SpecificTypeReference right, String operator, PsiElement elementContext) {
    if (operator.equals("??")) {
      return left.isDynamic() ? right : left;
    }
    if(operator.equals("+")) {
      if (left.isString() || right.isString()) return SpecificHaxeClassReference.getString(elementContext);
      return SpecificHaxeClassReference.getDynamic(elementContext);
    }
    if (operator.equals("-") || operator.equals("*") || operator.equals("/") || operator.equals("%")) {
      return SpecificHaxeClassReference.getFloat(elementContext);
    }
    if (operator.equals("&") || operator.equals("|") || operator.equals("^") ||
        operator.equals("<<") || operator.equals(">>") || operator.equals(">>>")
    ) {
      return SpecificHaxeClassReference.getInt(elementContext);
    }
    return SpecificHaxeClassReference.getBool(elementContext);
  }
}
