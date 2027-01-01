package com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.fqn;

import com.intellij.openapi.project.Project;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.data.HaxeComponentIndexData;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.HaxeComponentBaseIndex;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.indexer.HaxeFullyQualifiedNameIndexer;
import com.intellij.plugins.haxe.lang.psi.indexes.utils.HaxeIndexUtil;
import com.intellij.plugins.haxe.model.*;
import com.intellij.psi.PsiElement;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.indexing.DataIndexer;
import com.intellij.util.indexing.FileBasedIndex;
import com.intellij.util.indexing.FileContent;
import com.intellij.util.indexing.ID;
import com.intellij.util.io.EnumeratorStringDescriptor;
import com.intellij.util.io.KeyDescriptor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.fqn.HaxeFqnIndexUtil.infosOf;
import static com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.fqn.HaxeFqnIndexUtil.resolveModules;

public class HaxeFullyQualifiedMemberNameIndex extends HaxeComponentBaseIndex {

    private static final ID<String, HaxeComponentIndexData> INDEX = ID.create("HaxeFullyQualifiedMemberNameIndex");
    private static final int INDEX_VERSION = HaxeIndexUtil.BASE_INDEX_VERSION;


    @Override
    public @NotNull ID<String, HaxeComponentIndexData> getName() {
        return INDEX;
    }

    @Override
    public int getVersion() {
        return INDEX_VERSION;
    }

    @Override
    public @NotNull KeyDescriptor<String> getKeyDescriptor() {
        return EnumeratorStringDescriptor.INSTANCE;
    }


    @Override
    public @NotNull DataIndexer<String, HaxeComponentIndexData, FileContent> getIndexer() {
        return new HaxeFullyQualifiedNameIndexer(HaxeFullyQualifiedNameIndexer.CollectType.MEMBERS);
    }


    public static Collection<PsiElement> getByFqn(@NotNull String name, @NotNull Project project, @Nullable GlobalSearchScope scope) {

        Set<FullyQualifiedInfo> infos = infosOf(INDEX, name, scope);
        if (infos.isEmpty()) return List.of();

        List<PsiElement> results = new ArrayList<>();
        for (HaxeModuleModel moduleModel : resolveModules(INDEX, name, project, scope)) {
            for (FullyQualifiedInfo fqn : infos) {
                if (fqn.hasMemberName()) {
                    addMemberOrParameter(findMember(moduleModel, fqn), fqn, results);
                }
            }
        }
        return results;
    }

    @Nullable
    private static HaxeBaseMemberModel findMember(@NotNull HaxeModuleModel moduleModel, @NotNull FullyQualifiedInfo fqn) {
        if (fqn.moduleName.equals(fqn.getClassName())) {
            HaxeClassModel mainClass = moduleModel.getMainClass();
            return mainClass != null ? mainClass.getMemberSelf(fqn.memberName, null) : moduleModel.getMember(fqn.memberName, null);
        }
        if (fqn.hasClassName()) {
            HaxeClassModel classModel = moduleModel.getClass(fqn.className);
            return classModel != null ? classModel.getMemberSelf(fqn.memberName, null) : null;
        }
        // module-level member: the stored fqn carries no class segment
        return moduleModel.getMember(fqn.memberName, null);
    }


    /** Adds the member, or its parameter when the FQN names one. */
    private static void addMemberOrParameter(HaxeBaseMemberModel member, FullyQualifiedInfo fqn, List<PsiElement> results) {
        if (findAndAddMember(fqn, results, member)) return;
        if (member instanceof HaxeMethodModel methodModel) {
            findAndAddParameter(fqn, results, methodModel);
        }
    }

    private static boolean findAndAddMember(FullyQualifiedInfo fqn, List<PsiElement> results, HaxeBaseMemberModel member) {
        if(member != null && !fqn.hasParameterName()) {
            results.add(member.getBasePsi());
            return true;
        }
        return false;
    }

    private static boolean findAndAddParameter(FullyQualifiedInfo fqn, List<PsiElement> results, HaxeMethodModel methodModel) {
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
