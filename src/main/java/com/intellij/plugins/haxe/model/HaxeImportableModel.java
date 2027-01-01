/*
 * Copyright 2017-2018 Ilya Malanin
 * Copyright 2018-2020 Eric Bishton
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
package com.intellij.plugins.haxe.model;

import com.intellij.openapi.util.RecursionGuard;
import com.intellij.openapi.util.RecursionManager;
import com.intellij.plugins.haxe.lang.psi.*;
import com.intellij.openapi.vfs.VirtualFileManager;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

import static com.intellij.plugins.haxe.util.HaxeResolveUtil.getReferenceTextFromStubOrPsi;
import com.intellij.plugins.haxe.model.evaluator.HaxeEvaluationTaint;

public abstract class HaxeImportableModel implements HaxeExposableModel {
  protected final PsiElement basePsi;

  private static final RecursionGuard<typedefDeclarationRecursionKey> typeDefRecursionGuard = RecursionManager.createGuard("typeDefRecursionGuard");

  protected HaxeImportableModel(@NotNull PsiElement element) {
    this.basePsi = element;
  }

  @Nullable
  @Override
  public FullyQualifiedInfo getQualifiedInfo() {
    HaxeReferenceExpression referenceExpression = getReferenceExpression();
    if(referenceExpression == null) return null;
    String text = getReferenceTextFromStubOrPsi(referenceExpression);
    return new FullyQualifiedInfo(text);
  }

  @Nullable
  public abstract HaxeReferenceExpression getReferenceExpression();

  @NotNull
  public Set<HaxeModel> getExposedMembersInternal() {
    boolean isUsing = this instanceof HaxeUsingModel; // TODO should probably  do thins in a different way
    FullyQualifiedInfo qualifiedInfo = getQualifiedInfo();
    List<HaxeModel> result;
    result = HaxeProjectModel.fromElement(basePsi).resolve(qualifiedInfo, basePsi.getResolveScope());
    if (result != null && !result.isEmpty()) {
      HaxeModel firstItem = result.getFirst();
        if (firstItem instanceof HaxeFileModel fileModel) {
            result = isUsing ? fileModel.getModuleMembers() : fileModel.getExposedMembers();
        } else if (firstItem instanceof HaxePackageModel packageModel) {
            result = packageModel.getExposedMembers();
        }
    }
    return result == null ? Collections.emptySet() : new HashSet<>(result);
  }

  private static List<HaxeModel> getExposedMembersCached(final HaxeImportableModel importableModel) {


    return CachedValuesManager.getCachedValue(importableModel.getBasePsi(), () -> {
      Set<HaxeModel> exposedMembers = importableModel.getExposedMembersInternal();
      Set<Object> dependencies = new LinkedHashSet<>();
      dependencies.add(importableModel.getBasePsi());
      for (HaxeModel xMember : exposedMembers) {
        PsiElement member = xMember.getBasePsi();
        PsiFile file = member.getContainingFile();
        dependencies.add(file != null ? file : member);
      }
      if (exposedMembers.isEmpty()) {
        dependencies.add(PsiModificationTracker.MODIFICATION_COUNT);
      }
      boolean hasWildcard = importableModel instanceof HaxeImportModel importModel && importModel.hasWildcard();
      if (exposedMembers.isEmpty() || hasWildcard) {
        dependencies.add(VirtualFileManager.VFS_STRUCTURE_MODIFICATIONS);
      }
      //Sorting before returing as we have had some Non-idempotent computation exceptions that might be due to the item order
      // Note: these issues started after we started handling import.hx files per source root, so  there might be something
      // in that code that caused the order to be non deterministic.
      List<HaxeModel> list = exposedMembers.stream()
              .sorted(Comparator.comparing(haxeModel -> {
                FullyQualifiedInfo qualifiedInfo = haxeModel.getQualifiedInfo();
                return qualifiedInfo != null ? qualifiedInfo.toString() : haxeModel.getName();
              }))
              .toList();

      return new CachedValueProvider.Result<>(list, dependencies.toArray());
    });
  }

  @NotNull
  @Override
  public List<HaxeModel> getExposedMembers() {
    return getExposedMembersCached(this);
  }

  @Nullable
  protected HaxeModel getExposedMember(String name) {
    return getExposedMember(name, false);
  }
  protected HaxeModel getExposedMember(String name, boolean isUsing) {
    List<? extends HaxeModel> members = getExposedMembers();
    if (members.isEmpty()) return null;
    for (HaxeModel model : members) {
      if (name.equals(model.getName())) {
        // using imports does not seem to include modules
        if(isUsing && model instanceof HaxeModuleModel) continue;
        return model;
      }
    }
    // if not found with normal  name-search try to search typedefs and enums
    for (HaxeModel model : members) {
      if (model instanceof HaxeEnumModel enumModel) {
        HaxeModel memberFromEnum = getExposedMemberFromEnum(name, model, enumModel);
        if (memberFromEnum != null) return memberFromEnum;
      }

      else if (model instanceof HaxeClassModel classModel) {
        if (classModel.haxeClass instanceof HaxeTypedefDeclaration typedefDeclaration) {
          HaxeModel memberFromEnum = getExposedMemberFromTypeDefReference(name, model, typedefDeclaration);
          if (memberFromEnum != null) return memberFromEnum;
        }
      }
    }

    return null;
  }

  record typedefDeclarationRecursionKey(String memberName, HaxeTypedefDeclaration declaration){}
  @Nullable
  private static HaxeModel getExposedMemberFromTypeDefReference(String name, HaxeModel model, HaxeTypedefDeclaration typedefDeclaration) {
    HaxeTypeOrAnonymous typeOrAnonymous = typedefDeclaration.getTypeOrAnonymous();
    if (typeOrAnonymous != null) {
      HaxeType type = typeOrAnonymous.getType();
      if (type != null) {
        PsiElement resolve = type.getReferenceExpression().resolve();
        if (resolve instanceof HaxeTypedefDeclaration declaration) {
          typedefDeclarationRecursionKey recursionKey = new typedefDeclarationRecursionKey(name, declaration);
          HaxeModel haxeModel = HaxeEvaluationTaint.computeOrTaint(typeDefRecursionGuard, recursionKey, true, () ->
          {
             return getExposedMemberFromTypeDefReference(name, declaration.getModel(), declaration);
          });
          if (haxeModel != null) return haxeModel;
        }
        if (resolve instanceof  HaxeEnumDeclaration enumDeclaration) {
          if (enumDeclaration.getModel() instanceof  HaxeEnumModel enumModel) {
            HaxeModel memberFromEnum = getExposedMemberFromEnum(name, model, enumModel);
            if (memberFromEnum != null) return memberFromEnum;
          }
        }
      }
    }
    return null;
  }

  @Nullable
  private static HaxeModel getExposedMemberFromEnum(String name, HaxeModel model, HaxeEnumModel enumModel) {
    for (HaxeEnumValueModel enumModelValue : enumModel.getValues()) {
      if (name.equals(enumModelValue.getName())) {
        return enumModelValue;
      }
    }
    return null;
  }

  @Nullable
  public abstract PsiElement exposeByName(String name);

  @Override
  public String getName() {
    return null;
  }

  @NotNull
  @Override
  public PsiElement getBasePsi() {
    return this.basePsi;
  }

  @Nullable
  @Override
  public HaxeExposableModel getExhibitor() {
    return null;
  }

  @Override
  public boolean equals(Object o) {
    if (this == o) return true;
    if (!(o instanceof HaxeImportableModel)) return false;
    HaxeImportableModel model = (HaxeImportableModel)o;
    return getBasePsi().equals(model.getBasePsi());
  }

  @Override
  public int hashCode() {
    return Objects.hash(getBasePsi());
  }

  public boolean isValid() {
    return basePsi.isValid();
  }
}
