package com.intellij.plugins.haxe.v2.buildtools.cppia;

import com.intellij.execution.ExecutionException;
import com.intellij.openapi.project.Project;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.config.HaxeTarget;
import com.intellij.plugins.haxe.util.HaxeReadActions;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFile;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileType;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlArguments;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlFileParser;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildSections;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildWorkDirectories;
import com.intellij.plugins.haxe.v2.buildtools.HaxeToolPathResolver;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record CppiaScriptBuild(@NotNull String containerId, @NotNull List<String> command, @NotNull String workDirectory) {

  private static final String DEFAULT_SCRIPT_NAME = "script.cppia";

  @NotNull
  public static CppiaScriptBuild prepare(@NotNull Project project,
                                         @NotNull HaxeBuildFile scriptFile,
                                         @Nullable CppiaHostBuild host,
                                         @Nullable Path executable,
                                         boolean debug) throws ExecutionException {
    String section = selectedSection(project, scriptFile);
    Path script = scriptPath(project, scriptFile, executable);
    String workDirectory = CppiaHostBuild.workDirectoryOf(project, scriptFile);

    List<String> arguments = new ArrayList<>();
    if (host != null) {
      arguments.addAll(CppiaHostArguments.forScript(host.compilerArguments(), Path.of(host.workDirectory()), Path.of(workDirectory)));
    }
    List<String> declared = withoutTarget(HxmlArguments.parseLines(section.lines().toList()));
    arguments.addAll(CppiaHostArguments.withAbsoluteClassPaths(declared, Path.of(workDirectory)));
    if (debug && Collections.disjoint(arguments, HxmlFileParser.DEBUG_FLAGS)) {
      arguments.add("-debug");
    }
    if (host != null) {
      arguments.addAll(List.of("-D", "dll_import=" + CppiaHostArguments.slashed(host.exportInfo())));
    }
    arguments.addAll(List.of("-cppia", CppiaHostArguments.slashed(script)));

    HaxeBuildFile environmentFile = host != null ? host.buildFile() : scriptFile;
    String haxe = HaxeToolPathResolver.resolveHaxeExecutable(project, CppiaHostBuild.environmentSdk(project, environmentFile));
    List<String> command = new ArrayList<>(List.of(haxe));
    if (host != null) {
      command.add(writtenArguments(host.scriptArgumentsFile(), arguments));
    }
    else {
      command.addAll(arguments);
    }
    String containerId = CppiaHostBuild.containerIdOf(project, environmentFile);
    return new CppiaScriptBuild(containerId, List.copyOf(command), workDirectory);
  }

  @NotNull
  public static Path scriptPath(@NotNull Project project, @NotNull HaxeBuildFile scriptFile, @Nullable Path executable)
    throws ExecutionException {
    String fileName = scriptFile.file().getName();
    HaxeBuildFileInfo info = HxmlFileParser.parse(selectedSection(project, scriptFile));
    if (info.target() != null && info.target() != HaxeTarget.CPPIA) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.script.other.target", fileName));
    }
    if (info.targetOutput() != null) {
      return HaxeBuildWorkDirectories.resolve(project, scriptFile.file(), info.targetOutput());
    }
    if (executable == null) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.script.no.output", fileName));
    }
    return executable.resolveSibling(DEFAULT_SCRIPT_NAME);
  }

  @NotNull
  private static String selectedSection(@NotNull Project project, @NotNull HaxeBuildFile scriptFile) throws ExecutionException {
    if (scriptFile.type() != HaxeBuildFileType.HXML) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.script.not.hxml", scriptFile.file().getName()));
    }
    String section = HaxeReadActions.compute(() -> HaxeBuildSections.selectedSectionContent(project, scriptFile));
    if (section == null) throw CppiaHostBuild.unreadable(scriptFile);
    return section;
  }

  @NotNull
  private static List<String> withoutTarget(@NotNull List<String> arguments) {
    List<String> remaining = new ArrayList<>();
    for (int i = 0; i < arguments.size(); i++) {
      if (HxmlFileParser.targetForFlag(arguments.get(i)) == HaxeTarget.CPPIA) {
        i++;
        continue;
      }
      remaining.add(arguments.get(i));
    }
    return remaining;
  }

  @NotNull
  private static String writtenArguments(@NotNull Path file, @NotNull List<String> arguments) throws ExecutionException {
    try {
      Files.createDirectories(file.getParent());
      Files.write(file, CppiaHostArguments.asHxmlLines(arguments));
      return CppiaHostArguments.slashed(file);
    }
    catch (IOException e) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.script.arguments.unwritable", file.toString()), e);
    }
  }
}
