package com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.fqn;

import com.intellij.openapi.project.Project;
import com.intellij.plugins.haxe.lang.psi.HaxeClass;
import com.intellij.plugins.haxe.lang.psi.indexes.utils.HaxeIndexUtil;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.data.HaxeComponentIndexData;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.extension.HaxeComponentBaseIndex;
import com.intellij.plugins.haxe.lang.psi.indexes.filebased.indexer.HaxeFullyQualifiedNameIndexer;
import com.intellij.plugins.haxe.model.*;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.util.indexing.*;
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

public class HaxeFullyQualifiedClassNameIndex extends HaxeComponentBaseIndex {

    private static final ID<String, HaxeComponentIndexData> INDEX = ID.create("HaxeFullyQualifiedClassNameIndex");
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
        return new HaxeFullyQualifiedNameIndexer(HaxeFullyQualifiedNameIndexer.CollectType.TYPES);
    }


    public static Collection<String> getAllKeys(@NotNull Project project) {
        return FileBasedIndex.getInstance().getAllKeys(INDEX, project);
    }

    public static Collection<HaxeClass> getByFqn(@NotNull String name, @NotNull Project project, @Nullable GlobalSearchScope scope) {

        Set<FullyQualifiedInfo> infos = infosOf(INDEX, name, scope);
        if (infos.isEmpty()) return List.of();

        List<HaxeClass> results = new ArrayList<>();
        for (HaxeModuleModel moduleModel : resolveModules(INDEX, name, project, scope)) {
            for (FullyQualifiedInfo fqn : infos) {
                HaxeClassModel aClass = moduleModel.getClass(fqn.className);
                if (aClass != null) {
                    results.add(aClass.haxeClass);
                }
            }
        }
        return results;
    }
}
