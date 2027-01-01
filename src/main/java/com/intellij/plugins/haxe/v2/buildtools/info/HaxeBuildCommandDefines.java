package com.intellij.plugins.haxe.v2.buildtools.info;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeDefine;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlFileParser;
import com.intellij.plugins.haxe.v2.buildtools.HaxeContainers;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeEnvironmentStore;
import com.intellij.util.execution.ParametersListUtil;
import org.jetbrains.annotations.NotNull;

import java.util.List;

final class HaxeBuildCommandDefines {

  private HaxeBuildCommandDefines() {
  }

  @NotNull
  static List<HaxeDefine> of(@NotNull Project project, @NotNull VirtualFile buildFile) {
    String containerId = HaxeContainers.containerIdFor(project, buildFile);
    HaxeEnvironmentStore.CompileCommand command = HaxeEnvironmentStore.getInstance(project).getCompileCommand(containerId);
    if (command == null || !command.buildFilePath().equals(buildFile.getPath())) return List.of();
    return HxmlFileParser.definesAmong(ParametersListUtil.parse(command.arguments()));
  }
}
