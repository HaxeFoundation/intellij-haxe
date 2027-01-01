package com.intellij.plugins.haxe.v2.buildtools.cppia;

import com.intellij.execution.ExecutionException;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.config.HaxeTarget;
import com.intellij.plugins.haxe.util.HaxeReadActions;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFile;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInspector;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileType;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlArguments;
import com.intellij.plugins.haxe.v2.buildsystem.HxmlFileParser;
import com.intellij.plugins.haxe.v2.buildsystem.ProjectXmlParser;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildFileIncludes;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildSections;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildWorkDirectories;
import com.intellij.plugins.haxe.v2.buildtools.HaxeContainers;
import com.intellij.plugins.haxe.v2.buildtools.HaxeDebugAdditions;
import com.intellij.plugins.haxe.v2.buildtools.HaxeDebugAdditions.Debugger;
import com.intellij.plugins.haxe.v2.buildtools.HxcppExecutables;
import com.intellij.plugins.haxe.v2.buildtools.HxmlProjects;
import com.intellij.plugins.haxe.v2.buildtools.LimeProjects;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeEnvironmentStore;
import com.intellij.util.execution.ParametersListUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

public final class CppiaHostBuild {

  private static final String RUN_APP_PATH = "cppia-run";
  private static final String DEBUG_APP_PATH = "cppia-debug";

  private final HaxeBuildFile buildFile;
  private final String containerId;
  private final String workDirectory;
  private final List<String> command;
  private final List<String> declaredArguments;
  private final Path generatedArguments;
  private final Path executable;
  private final Path outputDirectory;
  private final String fileSuffix;
  private final List<Path> configurationFiles;
  private final List<Path> assets;

  private CppiaHostBuild(@NotNull Project project,
                         @NotNull HaxeBuildFile buildFile,
                         @NotNull List<String> command,
                         @NotNull List<String> declaredArguments,
                         @Nullable Path generatedArguments,
                         @Nullable Path executable,
                         @NotNull Path outputDirectory,
                         boolean debug) {
    this.buildFile = buildFile;
    this.containerId = containerIdOf(project, buildFile);
    this.workDirectory = workDirectoryOf(project, buildFile);
    this.declaredArguments = declaredArguments;
    this.generatedArguments = generatedArguments;
    this.executable = executable;
    this.outputDirectory = outputDirectory;
    this.fileSuffix = debug ? "-debug" : "";
    this.configurationFiles = configurationFilesOf(project, buildFile);
    this.assets = LimeProjects.isLimeFamily(buildFile.type()) ? assetsOf(configurationFiles) : List.of();
    this.command = command;
  }

  @NotNull
  public static CppiaHostBuild resolve(@NotNull Project project,
                                       @NotNull HaxeBuildFile buildFile,
                                       @NotNull String arguments,
                                       boolean debug) throws ExecutionException {
    List<String> extraArguments = ParametersListUtil.parse(arguments);
    if (LimeProjects.isLimeFamily(buildFile.type())) return limeHost(project, buildFile, extraArguments, debug);
    if (buildFile.type() == HaxeBuildFileType.HXML) return hxmlHost(project, buildFile, extraArguments, debug);
    throw new ExecutionException(HaxeDebuggerBundle.message("cppia.host.unsupported.file", buildFile.file().getName()));
  }

  @NotNull
  private static CppiaHostBuild limeHost(@NotNull Project project,
                                         @NotNull HaxeBuildFile buildFile,
                                         @NotNull List<String> extraArguments,
                                         boolean debug) throws ExecutionException {
    String content = HaxeReadActions.compute(() -> HaxeBuildFileInspector.loadText(buildFile.file()));
    if (content == null) throw unreadable(buildFile);
    boolean isXml = buildFile.type() != HaxeBuildFileType.HXP_PROJECT;

    List<String> arguments = new ArrayList<>();
    String appPath = LimeProjects.appPathAmong(extraArguments);
    if (appPath == null) {
      String root = isXml ? LimeProjects.appPath(content) : LimeProjects.DEFAULT_APP_PATH;
      appPath = root + "/" + (debug ? DEBUG_APP_PATH : RUN_APP_PATH);
      arguments.add(LimeProjects.appPathArgument(appPath));
    }
    arguments.addAll(extraArguments);
    if (debug) {
      arguments.add("-debug");
      arguments.add("--haxelib=" + HaxeDebugAdditions.HXCPP_DEBUG_SERVER_LIB);
    }

    String target = LimeProjects.hostPlatformTarget();
    Path workDirectory = Path.of(workDirectoryOf(project, buildFile));
    Path targetDirectory = LimeProjects.targetDirectoryUnder(resolvePath(workDirectory, appPath), target);
    Path executable = isXml ? LimeProjects.launcherIn(targetDirectory, content, target) : null;
    Path generatedArguments = LimeProjects.generatedArgumentsIn(targetDirectory, arguments);

    List<String> command = new ArrayList<>(
      LimeProjects.actionCommand(project, environmentSdk(project, buildFile), buildFile.file(), buildFile.type(),
                                 LimeProjects.BUILD_ACTION, List.of(target)));
    command.addAll(arguments);
    command.addAll(LimeProjects.FLAG_SPELLINGS.respell(scriptableDefines(targetDirectory, debug)));
    return new CppiaHostBuild(project, buildFile, List.copyOf(command), List.of(), generatedArguments, executable, targetDirectory, debug);
  }

  @NotNull
  private static CppiaHostBuild hxmlHost(@NotNull Project project,
                                         @NotNull HaxeBuildFile buildFile,
                                         @NotNull List<String> extraArguments,
                                         boolean debug) throws ExecutionException {
    String section = HaxeReadActions.compute(() -> HaxeBuildSections.selectedSectionContent(project, buildFile));
    if (section == null) throw unreadable(buildFile);
    HaxeBuildFileInfo info = HxmlFileParser.parse(section);
    if (info.target() != HaxeTarget.CPP || info.targetOutput() == null) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.host.not.cpp", buildFile.file().getName()));
    }

    Path outputDirectory = HaxeBuildWorkDirectories.resolve(project, buildFile.file(), info.targetOutput());
    List<String> arguments = new ArrayList<>(extraArguments);
    if (debug) {
      arguments.addAll(Objects.requireNonNull(HaxeDebugAdditions.forTarget(HaxeTarget.CPP, Debugger.DEFAULT)));
    }
    arguments.addAll(scriptableDefines(outputDirectory, debug));

    Path executable = HxcppExecutables.executable(project, buildFile, arguments);
    List<String> build = HxmlProjects.buildCommand(project, environmentSdk(project, buildFile), buildFile.file());
    List<String> command = new ArrayList<>(
      HaxeReadActions.compute(() -> HxmlProjects.scopeToSelectedSection(project, buildFile.file(), build)));
    command.addAll(arguments);

    List<String> declaredArguments = new ArrayList<>(HxmlArguments.parseLines(section.lines().toList()));
    declaredArguments.addAll(arguments);
    return new CppiaHostBuild(project, buildFile, List.copyOf(command), List.copyOf(declaredArguments), null, executable,
                              outputDirectory, debug);
  }

  @NotNull
  private static List<String> scriptableDefines(@NotNull Path outputDirectory, boolean debug) {
    String fileSuffix = debug ? "-debug" : "";
    return List.of("-D", "scriptable",
                   "-D", "dll_export=" + CppiaHostArguments.slashed(exportInfoIn(outputDirectory, fileSuffix)),
                   "-D", "dump-dependencies",
                   "-D", "dump-path=" + CppiaHostArguments.slashed(dumpDirectoryIn(outputDirectory, fileSuffix)));
  }

  @NotNull
  private static Path dumpDirectoryIn(@NotNull Path outputDirectory, @NotNull String fileSuffix) {
    return outputDirectory.resolve("cppia-host" + fileSuffix + ".dump");
  }

  @NotNull
  private static Path exportInfoIn(@NotNull Path outputDirectory, @NotNull String fileSuffix) {
    return outputDirectory.resolve("cppia-host" + fileSuffix + ".info");
  }

  @NotNull
  public HaxeBuildFile buildFile() {
    return buildFile;
  }

  @NotNull
  public String containerId() {
    return containerId;
  }

  @NotNull
  public String workDirectory() {
    return workDirectory;
  }

  @NotNull
  public List<String> command() {
    return command;
  }

  @Nullable
  public Path executable() {
    return executable;
  }

  @NotNull
  Path exportInfo() {
    return exportInfoIn(outputDirectory, fileSuffix);
  }

  @NotNull
  Path scriptArgumentsFile() {
    return outputDirectory.resolve("cppia-script" + fileSuffix + ".hxml");
  }

  @NotNull
  private Path recordFile() {
    return outputDirectory.resolve("cppia-host" + fileSuffix + ".build");
  }

  public boolean isUpToDate(@Nullable Path launchedExecutable) {
    CppiaBuildRecord record = CppiaBuildRecord.read(recordFile());
    return record != null && record.covers(signature(), outputs(launchedExecutable));
  }

  public void forgetBuild() throws ExecutionException {
    try {
      Files.deleteIfExists(recordFile());
    }
    catch (IOException e) {
      throw new ExecutionException(StringUtil.notNullize(e.getMessage()), e);
    }
  }

  public void recordBuild(long startedAt, @Nullable Path launchedExecutable) throws ExecutionException {
    try {
      Set<Path> inputs = new LinkedHashSet<>(configurationFiles);
      Path generatedDirectory = generatedArguments != null ? generatedArguments.getParent() : null;
      inputs.addAll(CppiaBuildRecord.compiledSources(dumpDirectoryIn(outputDirectory, fileSuffix), generatedDirectory));
      for (Path asset : assets) {
        inputs.addAll(filesUnder(asset));
      }
      CppiaBuildRecord.of(startedAt, signature(), outputs(launchedExecutable), inputs).write(recordFile());
    }
    catch (IOException | UncheckedIOException e) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.host.output.missing", StringUtil.notNullize(e.getMessage())), e);
    }
  }

  @NotNull
  private List<Path> outputs(@Nullable Path launchedExecutable) {
    return Stream.of(launchedExecutable, exportInfo(), generatedArguments)
      .filter(Objects::nonNull)
      .toList();
  }

  @NotNull
  private List<Path> filesUnder(@NotNull Path asset) throws IOException {
    try (Stream<Path> files = Files.walk(asset)) {
      return files
        .filter(file -> !file.startsWith(outputDirectory))
        .toList();
    }
  }

  @NotNull
  List<String> compilerArguments() throws ExecutionException {
    if (generatedArguments == null) return declaredArguments;
    try {
      return HxmlArguments.parseLines(Files.readAllLines(generatedArguments));
    }
    catch (IOException e) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.host.no.arguments", generatedArguments.toString()), e);
    }
  }

  @NotNull
  private List<String> signature() {
    List<String> signature = new ArrayList<>(command);
    signature.addAll(declaredArguments);
    return signature;
  }

  @NotNull
  private static List<Path> configurationFilesOf(@NotNull Project project, @NotNull HaxeBuildFile buildFile) {
    List<Path> files = new ArrayList<>();
    files.add(Path.of(buildFile.file().getPath()));
    for (String include : HaxeBuildFileIncludes.configurationIncludes(project, buildFile)) {
      files.add(Path.of(include));
    }
    return files;
  }

  @NotNull
  private static List<Path> assetsOf(@NotNull List<Path> projectFiles) {
    List<Path> assets = new ArrayList<>();
    for (Path projectFile : projectFiles) {
      for (String path : ProjectXmlParser.parseAssetPaths(contentOf(projectFile))) {
        Path asset = existingSibling(projectFile, path);
        if (asset != null) assets.add(asset);
      }
    }
    return assets;
  }

  @NotNull
  private static String contentOf(@NotNull Path file) {
    try {
      return Files.readString(file);
    }
    catch (IOException e) {
      return "";
    }
  }

  @Nullable
  private static Path existingSibling(@NotNull Path file, @NotNull String path) {
    try {
      Path sibling = file.resolveSibling(path).normalize();
      return Files.exists(sibling) ? sibling : null;
    }
    catch (InvalidPathException e) {
      return null;
    }
  }

  @NotNull
  private static Path resolvePath(@NotNull Path base, @NotNull String path) throws ExecutionException {
    try {
      return base.resolve(path).normalize();
    }
    catch (InvalidPathException e) {
      throw new ExecutionException(StringUtil.notNullize(e.getMessage()), e);
    }
  }

  @NotNull
  static String workDirectoryOf(@NotNull Project project, @NotNull HaxeBuildFile buildFile) {
    String workDirectory = HaxeBuildWorkDirectories.workDirectory(project, buildFile.file());
    return workDirectory != null ? workDirectory : buildFile.file().getParent().getPath();
  }

  @Nullable
  static String environmentSdk(@NotNull Project project, @NotNull HaxeBuildFile buildFile) {
    return HaxeEnvironmentStore.getInstance(project).getSdkName(containerIdOf(project, buildFile));
  }

  @NotNull
  static String containerIdOf(@NotNull Project project, @NotNull HaxeBuildFile buildFile) {
    return HaxeReadActions.compute(() -> HaxeContainers.containerIdFor(project, buildFile.file()));
  }

  @NotNull
  static ExecutionException unreadable(@NotNull HaxeBuildFile buildFile) {
    return new ExecutionException(HaxeDebuggerBundle.message("cppia.file.unreadable", buildFile.file().getPath()));
  }
}
