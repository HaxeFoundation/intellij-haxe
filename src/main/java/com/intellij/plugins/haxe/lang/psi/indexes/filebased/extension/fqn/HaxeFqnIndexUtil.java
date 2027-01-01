package com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.fqn;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.lang.psi.HaxeFile;
import com.intellij.plugins.haxe.lang.psi.HaxeModule;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.data.HaxeComponentIndexData;
import com.intellij.plugins.haxe.model.*;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.PsiManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.CommonProcessors;
import com.intellij.util.indexing.FileBasedIndex;
import com.intellij.util.indexing.ID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class HaxeFqnIndexUtil {


    @NotNull
    static List<HaxeModuleModel> resolveModules(ID<String, HaxeComponentIndexData> index, @NotNull String qName, @NotNull Project project, @Nullable GlobalSearchScope scope) {
        List<VirtualFile> files = new ArrayList<>();
        FileBasedIndex.getInstance().getFilesWithKey(index, Set.of(qName), new CommonProcessors.CollectProcessor<>(files), scope);

        List<HaxeModuleModel> modules = new ArrayList<>();
        for (VirtualFile virtualFile : files) {
            // the index can list files deleted before this read action;
            // findFile would throw on them rather than return null
            if (!virtualFile.isValid()) continue;
            PsiFile file = PsiManager.getInstance(project).findFile(virtualFile);
            if (file instanceof HaxeFile haxeFile
                && haxeFile.getModule() instanceof HaxeModule module
                && module.getModel() instanceof HaxeModuleModel moduleModel) {
                modules.add(moduleModel);
            }
        }
        return modules;
    }

    @NotNull
    static Set<FullyQualifiedInfo> infosOf(ID<String, HaxeComponentIndexData> index, @NotNull String qName, @Nullable GlobalSearchScope scope) {
        Set<FullyQualifiedInfo> infos = new LinkedHashSet<>();
        for (HaxeComponentIndexData value : FileBasedIndex.getInstance().getValues(index, qName, scope)) {
            infos.add(value.getFqn());
        }
        return infos;
    }

    static boolean findAndAddMember(FullyQualifiedInfo fqn, List<PsiElement> results, HaxeBaseMemberModel member) {
        if(member != null && !fqn.hasParameterName()) {
            results.add(member.getBasePsi());
            return true;
        }
        return false;
    }

    static boolean findAndAddParameter(FullyQualifiedInfo fqn, List<PsiElement> results, HaxeMethodModel methodModel) {
        List<HaxeParameterModel> parameters = methodModel.getParameters();
        for (HaxeParameterModel parameter : parameters) {
            if(fqn.getParameterName().equals(parameter.getName())) {
                results.add(parameter.getBasePsi());
                return true;
            }
        }
        return false;
    }
}
