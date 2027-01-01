package com.intellij.plugins.haxe.v2.buildtools.classpaths;

import com.intellij.openapi.fileTypes.FileTypeRegistry;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.HaxeFileType;
import com.intellij.psi.ResolveScopeEnlarger;
import com.intellij.psi.search.SearchScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;


/** Widens a Haxe file's resolve scope by its module's external classpaths ({@link HaxeExternalClasspathStore}). */
// TODO: the union over every build of the module; a per-context scope would limit a file to its own build's classpaths
public final class HaxeExternalClasspathResolveScopeEnlarger extends ResolveScopeEnlarger {

  @Override
  public @Nullable SearchScope getAdditionalResolveScope(@NotNull VirtualFile file, @NotNull Project project) {
    if (!FileTypeRegistry.getInstance().isFileOfType(file, HaxeFileType.INSTANCE)) return null;
    return HaxeExternalClasspaths.additionalScope(project, file);
  }
}
