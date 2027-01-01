package com.intellij.plugins.haxe.v2.buildtools;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.CapturingProcessHandler;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.openapi.application.PathManager;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.projectRoots.ProjectJdkTable;
import com.intellij.openapi.projectRoots.Sdk;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.buildsystem.ProjectXmlVocabulary;
import com.intellij.plugins.haxe.config.FrameworkTarget;
import com.intellij.plugins.haxe.config.HaxeTarget;
import com.intellij.plugins.haxe.config.LimeTarget;
import com.intellij.plugins.haxe.util.HaxeSdkUtilBase;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileType;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlArguments;
import com.intellij.plugins.haxe.v2.buildsystem.ProjectXmlParser;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeTargetOptions;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeTargetSelectionStore;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.intellij.plugins.haxe.util.HaxeEnvironmentVariables.AIR_SDK;

/**
 * Facts about lime-family projects (lime/openfl xml and lime HXP scripts):
 * which build-file types the lime tool owns, which CLI tool builds them and
 * the commands it accepts. The hxml counterpart is {@link HxmlProjects}.
 */
public final class LimeProjects {

  private static final Logger LOG = Logger.getInstance(LimeProjects.class);

  /** The lime tool's built-in actions, offered for every lime-family build file. */
  public static final List<String> DEFAULT_ACTIONS = List.of("test", "run", "build", "clean");

  /** The default action a lime-family file compiles with. */
  public static final String BUILD_ACTION = "build";

  /** The target flags whose packaged app is a host-launchable binary (see {@link #packagedBinary}). */
  public static final Set<String> HOST_LAUNCHABLE_TARGETS = Set.of("neko", "hl", "cpp", "windows", "linux", "mac");
  /** The bytecode a lime HL package runs: the obj bytecode copied into bin under this name, beside the renamed hl runtime. */
  public static final String HL_BOOT_FILE = "hlboot.dat";

  /** The target flags whose packaged artifact is a swf, hosted under adl for test runs. */
  public static final Set<String> FLASH_FAMILY_TARGETS = Set.of("flash", "air");

  /** The target flags whose packaged app runs in a BROWSER page, served and console-captured for test runs. */
  public static final Set<String> BROWSER_TARGETS = Set.of("html5");

  /** The folder, inside the export target directory, that lime writes a target's generated sources to (ApplicationMain, ManifestResources). */
  public static final String GENERATED_SOURCES_DIRECTORY = "haxe";
  /** The folder the swf library writes its generated asset classes to; a class path of its own, since the classes declare no package. */
  public static final String GENERATED_CLASSES_DIRECTORY = "_generated";

  /** The target flags lime builds through the HOST desktop platform (see {@link #outputDirectoryConfigKey}). */
  private static final Set<String> HOST_BUILT_TARGETS = Set.of("cpp", "hl", "neko", "java", "cs");

  /** The app file every lime platform falls back to when the project xml declares none. */
  private static final String DEFAULT_APP_FILE = "MyApplication";

  /** The export root every lime target builds under when the project xml declares no {@code <app path>}. */
  public static final String DEFAULT_APP_PATH = "bin";

  private static final String AIR_SDK_DEFINE_PREFIX = "-DAIR_SDK=";

  /** The lime flag overriding the project's {@code <app path>}, attached spelling like the define above. */
  private static final String APP_PATH_FLAG = "--app-path=";

  /**
   * lime's forwarding forms (lime 8.3.2): ATTACHED defines ({@code -Dname=value}:
   * the two-word spelling trips a lime bug duplicating the value),
   * {@code --source=} for classpaths and {@code --haxeflag=} for macros - lime
   * turns each haxeflag value into one hxml line, so a macro call with spaces
   * needs no quoting.
   */
  public static final HaxeToolFlagSpellings FLAG_SPELLINGS = new HaxeToolFlagSpellings("-D", "--source=", "--haxeflag=--macro ");

  private LimeProjects() {
  }

  /** The {@code <app file>} name the tool packages under: the declared one, else lime's default. */
  @NotNull
  public static String appFile(@NotNull String content) {
    return appFileOrDefault(ProjectXmlParser.parseAppFile(content));
  }

  /** The declared {@code <app file>} name, or lime's default when the project xml declares none. */
  @NotNull
  private static String appFileOrDefault(@Nullable String declaredAppFile) {
    return StringUtil.defaultIfEmpty(declaredAppFile, DEFAULT_APP_FILE);
  }

  /** The {@code <app path>} export root: the declared one, else lime's default. */
  @NotNull
  public static String appPath(@NotNull String content) {
    return StringUtil.defaultIfEmpty(ProjectXmlParser.parseAppPath(content), DEFAULT_APP_PATH);
  }

  /** True for the types the lime tool can build; a plain hxp SCRIPT is not one of them. */
  public static boolean isLimeFamily(@Nullable HaxeBuildFileType type) {
    return type == HaxeBuildFileType.OPENFL || type == HaxeBuildFileType.LIME || type == HaxeBuildFileType.HXP_PROJECT;
  }

  /** The include file the build tool merges from the library in that folder as a nested project; null when the library ships none. */
  @Nullable
  public static VirtualFile libraryIncludeFile(@NotNull VirtualFile libraryRoot) {
    for (String name : ProjectXmlVocabulary.LIBRARY_INCLUDE_FILE_NAMES) {
      VirtualFile include = libraryRoot.findChild(name);
      if (include != null && !include.isDirectory()) return include;
    }
    return null;
  }

  /** The CLI tool that builds the file: openfl projects go through the openfl wrapper, everything else through lime. */
  @NotNull
  public static String toolFor(@NotNull HaxeBuildFileType type) {
    return type == HaxeBuildFileType.OPENFL ? "openfl" : "lime";
  }

  /** The file's currently selected lime target as the tool's target flag (e.g. "html5", "windows"). */
  @NotNull
  public static String selectedTargetFlag(@NotNull Project project,
                                          @NotNull HaxeBuildFileType type,
                                          @NotNull VirtualFile file) {
    return HaxeTargetOptions.targetFlagFor(type, HaxeTargetSelectionStore.getInstance(project).getSelectedTargetId(file));
  }

  /** The selected target's full flag list — the target word plus configured extras (e.g. "-64"). */
  @NotNull
  public static List<String> selectedTargetFlags(@NotNull Project project,
                                                 @NotNull HaxeBuildFileType type,
                                                 @NotNull VirtualFile file) {
    return HaxeTargetOptions.targetFlagsFor(type, HaxeTargetSelectionStore.getInstance(project).getSelectedTargetId(file));
  }

  /// Whether the command is a `haxelib run lime|openfl …` invocation. The lime
  /// tool treats `--connect` as a haxe flag and forwards it together with the
  /// port after it into the haxe builds it generates, so these commands can
  /// use the compilation server too.
  public static boolean isToolCommand(@NotNull List<String> command) {
    if (command.size() < 3 || !"run".equals(command.get(1))) return false;
    String tool = command.get(2);
    return tool.equals("lime") || tool.equals("openfl");
  }

  /** One of the tool's actions as a full command line, using the file's selected target (all its flags). */
  @NotNull
  public static List<String> actionCommand(@NotNull Project project,
                                           @Nullable String environmentSdk,
                                           @NotNull VirtualFile file,
                                           @NotNull HaxeBuildFileType type,
                                           @NotNull String actionName) {
    return actionCommand(project, environmentSdk, file, type, actionName, selectedTargetFlags(project, type, file));
  }

  @NotNull
  public static List<String> actionCommand(@NotNull Project project,
                                           @Nullable String environmentSdk,
                                           @NotNull VirtualFile file,
                                           @NotNull HaxeBuildFileType type,
                                           @NotNull String actionName,
                                           @NotNull List<String> targetFlags) {
    String haxelib = HaxeToolPathResolver.resolveHaxelibExecutable(project, environmentSdk);
    List<String> command = new ArrayList<>(List.of(haxelib, "run", toolFor(type), actionName, file.getName()));
    command.addAll(targetFlags);
    command.addAll(airSdkDefine(project, targetFlags));
    return command;
  }

  /**
   * The air target's packaging and launch tools live in the AIR SDK, which
   * the lime tool locates through the AIR_SDK define - without it every air
   * action fails with "You must define AIR_SDK". The configured Flex/AIR SDK
   * entry's home supplies it; a CLI define lands after the project xml's, so
   * the IDE's SDK selection wins over a value hardcoded there. Attached -D
   * spelling: the two-word form trips a lime bug duplicating the value.
   */
  @NotNull
  private static List<String> airSdkDefine(@NotNull Project project, @NotNull List<String> targetFlags) {
    if (!targetFlags.contains("air")) return List.of();
    String flexSdkName = HaxeToolPathResolver.resolveFlexSdkName(project, null);
    Sdk sdk = flexSdkName == null ? null : ProjectJdkTable.getInstance().findJdk(flexSdkName);
    if (sdk == null || sdk.getHomePath() == null) return List.of();
    return List.of(AIR_SDK_DEFINE_PREFIX + sdk.getHomePath());
  }

  /**
   * The file's effective haxe arguments from the tool's display mode
   * ({@code haxelib run lime|openfl display <file> <target>}), prefixed with
   * {@code --cwd <project dir>} so relative paths resolve against the
   * project. Null when the tool fails. Spawns a process - never call under
   * the read lock. The command runs under an export root without a cache
   * (see {@link #displayCommandLine}), so the output is a fresh evaluation
   * and does not echo flags of earlier builds.
   */
  @Nullable
  public static List<String> displayArguments(@NotNull String haxelibExecutable,
                                              @NotNull String tool,
                                              @NotNull String directory,
                                              @NotNull String fileName,
                                              @NotNull String targetFlag,
                                              int timeoutMs) {
    GeneralCommandLine commandLine = displayCommandLine(haxelibExecutable, tool, directory, fileName, targetFlag);
    try {
      ProcessOutput output = new CapturingProcessHandler(commandLine).runProcess(timeoutMs);
      if (output.isTimeout()) {
        LOG.warn(tool + " display timed out after " + timeoutMs + "ms for " + fileName + " " + targetFlag);
        return null;
      }
      if (output.getExitCode() != 0) {
        String stderr = StringUtil.trimLog(output.getStderr(), 500);
        LOG.warn(tool + " display failed (exit " + output.getExitCode() + ") for " + fileName + " " + targetFlag + ": " + stderr);
        return null;
      }
      List<String> arguments = HxmlArguments.parseLines(output.getStdoutLines());
      if (arguments.isEmpty()) {
        LOG.warn(tool + " display produced no haxe arguments for " + fileName + " " + targetFlag);
        return null;
      }
      List<String> withCwd = new ArrayList<>(List.of(HxmlArguments.CWD_FLAG, directory));
      withCwd.addAll(arguments);
      return List.copyOf(withCwd);
    }
    catch (ExecutionException e) {
      LOG.warn(tool + " display could not be spawned for " + fileName + ": " + e.getMessage());
      return null;
    }
  }

  /**
   * The display invocation, pointed at an export root no build uses. Under
   * the project's own export root lime prints the CACHED
   * {@code <app path>/<target>/haxe/<build type>.hxml} verbatim whenever that
   * file is newer than the project file. An edit to an included file or a
   * library's include.xml is not part of that check, and the cached file
   * carries the last build's flags ({@code --connect <port>}, test-runner
   * macros). Under a
   * root without a cache the tool evaluates the project fresh in memory and
   * writes nothing there.
   */
  @NotNull
  public static GeneralCommandLine displayCommandLine(@NotNull String haxelibExecutable,
                                                      @NotNull String tool,
                                                      @Nullable String directory,
                                                      @NotNull String fileName,
                                                      @NotNull String targetFlag) {
    String appPathArgument = APP_PATH_FLAG + displayAppPath();
    return new GeneralCommandLine()
      .withExePath(haxelibExecutable)
      .withParameters("run", tool, "display", fileName, targetFlag, appPathArgument)
      .withWorkDirectory(directory);
  }

  /** The export root display runs are pointed at: a plugin folder under the IDE's system directory, never created. */
  @NotNull
  static String displayAppPath() {
    return PathManager.getSystemDir()
      .resolve("haxe")
      .resolve("lime-display")
      .toString();
  }

  /**
   * Environment additions a resolved tool command needs when spawned: lime
   * 8.3.2's air packaging GUARDS on the AIR_SDK define but READS the value
   * from project.environment - only a real environment variable lands in
   * both maps, so the CLI define alone crashes the packaging step on a null
   * path. The injected define (see {@link #airSdkDefine}) is mirrored into
   * the process environment; commands without it get no additions.
   */
  @NotNull
  public static Map<String, String> commandEnvironment(@NotNull List<String> command) {
    for (String argument : command) {
      if (argument.startsWith(AIR_SDK_DEFINE_PREFIX)) {
        return Map.of(AIR_SDK, argument.substring(AIR_SDK_DEFINE_PREFIX.length()));
      }
    }
    return Map.of();
  }

  /** Whether the flag's tests run under an IDE-provided host (adl for the flash family, a served browser page for html5). */
  public static boolean isHostedTarget(@NotNull String targetFlag) {
    return FLASH_FAMILY_TARGETS.contains(targetFlag) || BROWSER_TARGETS.contains(targetFlag);
  }

  /** Whether the flag is lime's air target - the one swf build launched under adl instead of the standalone player. */
  public static boolean isAirTarget(@Nullable String targetFlag) {
    return "air".equals(targetFlag);
  }

  public static boolean isElectronTarget(@Nullable String targetFlag) {
    return "electron".equals(targetFlag);
  }

  /**
   * The html5 build's packaged web root ({@code <app path>/html5/bin}, lime's
   * own index.html inside), or null for other targets or without an app path.
   */
  @Nullable
  public static Path packagedWebRoot(@NotNull VirtualFile projectFile, @NotNull String content, @NotNull String targetFlag) {
    if (!BROWSER_TARGETS.contains(targetFlag)) return null;
    return exportBinDirectory(projectFile, content, targetFlag);
  }

  /** The packaged swf a flash/air build exports ({@code <app path>/<target>/bin/<app file>.swf}), or null for another target. */
  @Nullable
  public static Path packagedSwf(@NotNull VirtualFile projectFile, @NotNull String content, @NotNull String targetFlag) {
    if (!FLASH_FAMILY_TARGETS.contains(targetFlag)) return null;
    return exportBinDirectory(projectFile, content, targetFlag)
      .resolve(appFile(content) + ".swf")
      .normalize();
  }

  /**
   * The haxe compilation target behind a lime CLI target id: the mapping of
   * {@link LimeTarget} (the targets the settings offer), plus the ids the
   * tool accepts that the settings do not list. Null for an unknown id.
   */
  @Nullable
  public static HaxeTarget targetFor(@NotNull String targetFlag) {
    HaxeTarget listed = FrameworkTarget.outputTargetFor(LimeTarget.values(), targetFlag);
    if (listed != null) return listed;
    return switch (targetFlag) {
      case "cpp" -> HaxeTarget.CPP;
      case "cppia" -> HaxeTarget.CPPIA;
      case "java" -> HaxeTarget.JAVA;
      case "cs" -> HaxeTarget.CSHARP;
      default -> null;
    };
  }

  /**
   * The launchable binary a lime build packages for a host target:
   * {@code <app path>/<target dir>/bin/<app file>[.exe]}, relative to the
   * project file. Neko output is wrapped in a launcher executable and an HL
   * build ships a renamed copy of the hl runtime beside its hlboot.dat — for
   * all host targets the packaged binary itself is what runs. A mac build
   * packages a {@code .app} bundle; the binary is the executable inside it.
   * Null when the target is not host-launchable. Reads the xml alone, so a
   * {@code <platform>.output-directory} config value is invisible here; the
   * overload taking the EVALUATED output honours it.
   */
  @Nullable
  public static Path packagedBinary(@NotNull VirtualFile projectFile, @NotNull String content, @NotNull String targetFlag) {
    if (!HOST_LAUNCHABLE_TARGETS.contains(targetFlag)) return null;
    String platformTarget = platformTarget(targetFlag);
    return exportBinDirectory(projectFile, content, targetFlag)
      .resolve(packagedLauncher(platformTarget, appFile(content)))
      .normalize();
  }

  /**
   * The folders a lime build compiles its generated sources from, as
   * absolute paths: {@code <app path>/<target dir>/haxe} and its
   * {@code _generated} subfolder, which is a class path of its own because
   * its classes declare no package. They exist only once a build has run.
   * Reads the xml alone, like {@link #packagedBinary(VirtualFile, String, String)}.
   */
  // TODO: a <platform>.output-directory config value moves the export target directory; honour it from the evaluation
  @NotNull
  public static List<Path> generatedSourceDirectories(@NotNull Path projectDirectory, @NotNull String content, @NotNull String targetFlag) {
    Path generated = exportTargetDirectory(projectDirectory, content, targetFlag).resolve(GENERATED_SOURCES_DIRECTORY);
    return List.of(generated, generated.resolve(GENERATED_CLASSES_DIRECTORY));
  }

  /**
   * The launchable binary behind a host target's EVALUATED output (the path
   * the parser tool reports, honouring the project's output-directory):
   * desktop and neko evaluations name the launcher itself; an HL evaluation
   * ({@code obj/ApplicationMain.hl}) and an output naming the obj directory
   * itself mean the launcher in {@code bin} beside {@code obj}.
   * Null when the target is not host-launchable.
   */
  @Nullable
  public static Path packagedBinary(@NotNull Path evaluatedOutput, @NotNull String targetFlag, @NotNull String appFile) {
    if (!HOST_LAUNCHABLE_TARGETS.contains(targetFlag)) return null;
    Path binDir = binDirBesideObj(evaluatedOutput);
    if (binDir == null) return evaluatedOutput;
    return binDir.resolve(packagedLauncher(platformTarget(targetFlag), appFile)).normalize();
  }

  /** The bin directory beside obj when the evaluated output is the obj directory or a file directly in it; null otherwise. */
  @Nullable
  public static Path binDirBesideObj(@NotNull Path evaluatedOutput) {
    Path objDir = isObjDirectory(evaluatedOutput) ? evaluatedOutput : evaluatedOutput.getParent();
    if (objDir == null || !isObjDirectory(objDir)) return null;
    return objDir.resolveSibling("bin");
  }

  private static boolean isObjDirectory(@NotNull Path path) {
    return "obj".equals(String.valueOf(path.getFileName()));
  }

  /** Lime's export layout, shared by every packaged-artifact lookup: the target's export directory plus {@code bin}. */
  @NotNull
  private static Path exportBinDirectory(@NotNull VirtualFile projectFile, @NotNull String content, @NotNull String targetFlag) {
    return exportTargetDirectory(Path.of(projectFile.getParent().getPath()), content, targetFlag).resolve("bin");
  }

  /**
   * The directory a target exports into: {@code <app path>/<target dir>}
   * under the project directory, the app path defaulting to {@code bin}.
   */
  @NotNull
  private static Path exportTargetDirectory(@NotNull Path projectDirectory, @NotNull String content, @NotNull String targetFlag) {
    return targetDirectoryUnder(projectDirectory.resolve(appPath(content)), targetFlag);
  }

  @NotNull
  public static Path targetDirectoryUnder(@NotNull Path exportRoot, @NotNull String targetFlag) {
    return exportRoot
      .resolve(targetDirectory(platformTarget(targetFlag)))
      .normalize();
  }

  @NotNull
  public static Path launcherIn(@NotNull Path targetDirectory, @NotNull String content, @NotNull String targetFlag) {
    return targetDirectory
      .resolve("bin")
      .resolve(packagedLauncher(platformTarget(targetFlag), appFile(content)))
      .normalize();
  }

  @NotNull
  public static Path generatedArgumentsIn(@NotNull Path targetDirectory, @NotNull List<String> toolArguments) {
    String buildType = toolArguments.contains("-debug") ? "debug" : toolArguments.contains("-final") ? "final" : "release";
    return targetDirectory
      .resolve(GENERATED_SOURCES_DIRECTORY)
      .resolve(buildType + ".hxml");
  }

  @NotNull
  public static String appPathArgument(@NotNull String appPath) {
    return APP_PATH_FLAG + appPath;
  }

  @Nullable
  public static String appPathAmong(@NotNull List<String> toolArguments) {
    return toolArguments.stream()
      .filter(argument -> argument.startsWith(APP_PATH_FLAG))
      .map(argument -> argument.substring(APP_PATH_FLAG.length()))
      .reduce((first, last) -> last)
      .orElse(null);
  }

  /** The lime platform that builds the target: the host desktop platform behind the tool's "cpp" alias, the flag itself otherwise. */
  @NotNull
  private static String platformTarget(@NotNull String targetFlag) {
    return targetFlag.equals("cpp") ? hostPlatformTarget() : targetFlag;
  }

  /** The export subdirectory a platform target builds into by default; lime names the mac one "macos". */
  @NotNull
  private static String targetDirectory(@NotNull String platformTarget) {
    return platformTarget.equals("mac") ? "macos" : platformTarget;
  }

  /**
   * The launcher a build leaves in its bin, named for the TARGET platform:
   * {@code <app file>.exe} for windows, {@code <app file>} for linux, the
   * executable inside the .app bundle for mac. Neko and HL package a renamed
   * copy of the host runtime, so they take the host's executable suffix.
   */
  @NotNull
  private static String packagedLauncher(@NotNull String platformTarget, @NotNull String appFile) {
    return switch (platformTarget) {
      case "windows" -> appFile + ".exe";
      case "linux" -> appFile;
      case "mac" -> macBundleExecutable(appFile);
      default -> HaxeSdkUtilBase.getExecutableName(appFile);
    };
  }

  /** The executable inside the {@code .app} bundle a mac build packages - the bundle itself is a directory, not a launchable file. */
  @NotNull
  private static String macBundleExecutable(@NotNull String appFile) {
    return appFile + ".app/Contents/MacOS/" + appFile;
  }

  /** The lime target naming the host desktop platform. */
  @NotNull
  public static String hostPlatformTarget() {
    if (SystemInfo.isWindows) return "windows";
    return SystemInfo.isMac ? "mac" : "linux";
  }

  /// The project-xml config key lime's platform reads its export subdirectory
  /// from (`<config:air output-directory="dist"/>` → `air.output-directory`).
  /// Targets built through the host desktop platform (cpp, hl, neko, java,
  /// cs) read the HOST platform's key, as lime routes them to that platform.
  @NotNull
  public static String outputDirectoryConfigKey(@NotNull String targetFlag) {
    String platform = HOST_BUILT_TARGETS.contains(targetFlag) ? hostPlatformTarget() : targetFlag;
    return platform + ".output-directory";
  }

  /// The compile artifact per lime's export layout (`<app path>/<target dir>/...`),
  /// RELATIVE to the project file - the shape the parser-tool evaluation
  /// reports. `outputDirectory` is the project's `<platform>.output-directory`
  /// config value (see [#outputDirectoryConfigKey]), null for lime's default
  /// directory. Only the targets Build & run can launch need one; the packaged*
  /// lookups above answer the same layout as absolute paths at launch time.
  @Nullable
  public static String relativeTargetOutput(@NotNull String targetFlag,
                                            @NotNull String appPath,
                                            @NotNull String declaredAppFile,
                                            @Nullable String outputDirectory) {
    String appFile = appFileOrDefault(declaredAppFile);
    String platformTarget = platformTarget(targetFlag);
    String targetRoot = appPath + "/" + StringUtil.defaultIfEmpty(outputDirectory, targetDirectory(platformTarget));
    return switch (platformTarget) {
      case "hl" -> targetRoot + "/obj/ApplicationMain.hl";
      case "html5" -> targetRoot + "/bin/" + appFile + ".js";
      // air: the descriptor (application.xml) sits at the target root with the content swf in bin beside it
      case "flash", "air" -> targetRoot + "/bin/" + appFile + ".swf";
      // desktop: lime copies the built executable into bin, named after
      // <app file>, independent of -debug (unlike raw hxcpp's Main-debug.exe);
      // neko is wrapped in a launcher executable named after the app
      case "windows", "linux", "mac", "neko" -> targetRoot + "/bin/" + packagedLauncher(platformTarget, appFile);
      default -> null;
    };
  }
}
