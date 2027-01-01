package com.intellij.plugins.haxe.v2.buildtools.cppia;

import com.intellij.plugins.haxe.config.HaxeTarget;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeDefine;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlArguments;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlFileParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class CppiaHostArguments {

  private static final Set<String> HOST_ONLY_DEFINES = Set.of(
    "scriptable", "dll_export", "dll_import", "no_compilation", "dump_dependencies", "dump_path");
  private static final Set<String> HOST_ONLY_FLAGS = Set.of("--no-output", "--prompt", "-prompt", "--gen-hx-classes");
  private static final Set<String> HOST_ONLY_VALUE_FLAGS = Set.of(
    "-resource", "--resource", "-r", "-cmd", "--cmd", "--connect", HxmlArguments.CWD_FLAG, "-C", "-xml", "--xml", "--json");

  private CppiaHostArguments() {
  }

  @NotNull
  static List<String> forScript(@NotNull List<String> hostArguments, @NotNull Path hostDirectory, @NotNull Path scriptDirectory) {
    Path hostBase = resolveOrSelf(hostDirectory, HxmlArguments.workDirectory(hostArguments));
    List<String> arguments = new ArrayList<>();
    if (!hostBase.equals(scriptDirectory.normalize())) {
      arguments.addAll(List.of("-cp", slashed(hostBase)));
    }
    for (int i = 0; i < hostArguments.size(); i++) {
      String argument = hostArguments.get(i);
      if (HxmlFileParser.isRunFlag(argument)) break;
      if (HOST_ONLY_FLAGS.contains(argument)) continue;
      String value = i + 1 < hostArguments.size() ? hostArguments.get(i + 1) : null;
      if (isHostOnly(argument, value)) {
        i++;
        continue;
      }
      arguments.add(argument);
    }
    return withAbsoluteClassPaths(arguments, hostBase);
  }

  @NotNull
  static List<String> withAbsoluteClassPaths(@NotNull List<String> arguments, @NotNull Path directory) {
    Path base = resolveOrSelf(directory, HxmlArguments.workDirectory(arguments));
    List<String> absolute = new ArrayList<>(arguments);
    for (int i = 1; i < absolute.size(); i++) {
      if (HxmlFileParser.CLASSPATH_FLAGS.contains(absolute.get(i - 1))) {
        absolute.set(i, absolute(base, absolute.get(i)));
      }
    }
    return absolute;
  }

  @NotNull
  static List<String> asHxmlLines(@NotNull List<String> arguments) {
    List<String> lines = new ArrayList<>();
    boolean open = false;
    for (String argument : arguments) {
      if (open && !argument.startsWith("-")) {
        lines.add(lines.removeLast() + " " + argument);
        open = false;
        continue;
      }
      lines.add(argument);
      open = argument.startsWith("-");
    }
    return lines;
  }

  private static boolean isHostOnly(@NotNull String flag, @Nullable String value) {
    if (HOST_ONLY_VALUE_FLAGS.contains(flag) || HxmlFileParser.isMainFlag(flag)) return true;
    HaxeTarget target = HxmlFileParser.targetForFlag(flag);
    if (target != null) return target != HaxeTarget.INTERP;
    if (value == null || !HxmlFileParser.DEFINE_FLAGS.contains(flag)) return false;
    List<HaxeDefine> defines = HxmlFileParser.definesAmong(List.of(flag, value));
    return defines.stream().anyMatch(define -> HOST_ONLY_DEFINES.contains(HaxeDefine.compilerName(define.name())));
  }

  @NotNull
  private static Path resolveOrSelf(@NotNull Path base, @Nullable Path directory) {
    return (directory == null ? base : base.resolve(directory)).normalize();
  }

  @NotNull
  static String slashed(@NotNull Path path) {
    return path.toString().replace('\\', '/');
  }

  @NotNull
  private static String absolute(@NotNull Path base, @NotNull String path) {
    try {
      return slashed(base.resolve(path).normalize());
    }
    catch (InvalidPathException e) {
      return path;
    }
  }
}
