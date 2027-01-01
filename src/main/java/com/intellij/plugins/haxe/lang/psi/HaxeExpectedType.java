package com.intellij.plugins.haxe.lang.psi;

import com.intellij.plugins.haxe.model.type.ResultHolder;
import com.intellij.plugins.haxe.model.type.SpecificFunctionReference;
import com.intellij.plugins.haxe.model.type.SpecificHaxeClassReference;
import com.intellij.plugins.haxe.model.type.SpecificTypeReference;
import org.jetbrains.annotations.Nullable;

final class HaxeExpectedType {

  private HaxeExpectedType() {
  }

  @Nullable
  static ResultHolder returnType(@Nullable ResultHolder type) {
    return unwrapped(type) instanceof SpecificFunctionReference function ? function.getReturnType() : null;
  }

  @Nullable
  private static SpecificTypeReference unwrapped(@Nullable ResultHolder type) {
    if (type == null) return null;
    return type.getType() instanceof SpecificHaxeClassReference reference
           ? reference.fullyResolveTypeDefAndUnwrapNullTypeReference()
           : type.getType();
  }
}
