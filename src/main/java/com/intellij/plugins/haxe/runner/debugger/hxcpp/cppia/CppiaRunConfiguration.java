package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.Executor;
import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.execution.configurations.RunProfileState;
import com.intellij.execution.configurations.RuntimeConfigurationError;
import com.intellij.execution.configurations.RuntimeConfigurationException;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.options.SettingsEditor;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.InvalidDataException;
import com.intellij.openapi.util.JDOMExternalizerUtil;
import com.intellij.openapi.util.WriteExternalException;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.runner.debugger.dap.ide.DapCommandLineRunningState;
import com.intellij.plugins.haxe.runner.debugger.dap.ide.DapExecutableRunConfigurationBase;
import com.intellij.plugins.haxe.util.HaxeReadActions;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFile;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileScanner;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildClasspaths;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildWorkDirectories;
import com.intellij.plugins.haxe.v2.buildtools.cppia.CppiaHostBuild;
import com.intellij.plugins.haxe.v2.buildtools.cppia.CppiaScriptBuild;
import com.intellij.plugins.haxe.v2.runconfig.HaxeLaunchScopes;
import com.intellij.psi.search.GlobalSearchScope;
import org.jdom.Element;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public class CppiaRunConfiguration extends DapExecutableRunConfigurationBase {

  public static final String SCRIPT_VARIABLE = "${script}";

  private static final String HOST_BUILD_FILE = "hostBuildFile";
  private static final String HOST_ARGUMENTS = "hostArguments";
  private static final String SCRIPT_BUILD_FILE = "scriptBuildFile";

  private String hostBuildFilePath = "";
  private String hostArguments = "";
  private String scriptBuildFilePath = "";

  public CppiaRunConfiguration(String name, Project project, ConfigurationFactory factory) {
    super(name, project, factory);
  }

  public String getHostBuildFilePath() {
    return hostBuildFilePath;
  }

  public void setHostBuildFilePath(@Nullable String path) {
    hostBuildFilePath = orEmpty(path);
  }

  public String getHostArguments() {
    return hostArguments;
  }

  public void setHostArguments(@Nullable String arguments) {
    hostArguments = orEmpty(arguments);
  }

  public String getScriptBuildFilePath() {
    return scriptBuildFilePath;
  }

  public void setScriptBuildFilePath(@Nullable String path) {
    scriptBuildFilePath = orEmpty(path);
  }

  @Override
  public @NotNull SettingsEditor<? extends RunConfiguration> getConfigurationEditor() {
    return new CppiaRunConfigurationEditor(getProject());
  }

  @Override
  public RunProfileState getState(@NotNull Executor executor, @NotNull ExecutionEnvironment env) throws ExecutionException {
    requireModule();
    boolean debug = DefaultDebugExecutor.EXECUTOR_ID.equals(executor.getId());
    return new DapCommandLineRunningState(env, () -> createCommandLine(debug));
  }

  public @NotNull GeneralCommandLine createCommandLine(boolean debug) throws ExecutionException {
    Path executable = existingExecutable(launchedExecutable(debug));
    Path workDirectory = getWorkingDirectory().isBlank() ? executable.getParent() : resolveWorkingDirectory();
    return commandLineFor(executable, workDirectory);
  }

  @Override
  public void checkConfiguration() throws RuntimeConfigurationException {
    if (getConfigurationModule().getModule() == null) {
      throw new RuntimeConfigurationError(HaxeDebuggerBundle.message("hxcpp.runner.no.module"));
    }
    if (hostBuildFilePath.isBlank() && getExecutablePath().isBlank()) {
      throw new RuntimeConfigurationError(HaxeDebuggerBundle.message("cppia.runner.no.host"));
    }
    try {
      CppiaHostBuild host = hostBuild(false);
      Path executable = executableOf(host);
      if (executable == null) {
        throw new RuntimeConfigurationError(HaxeDebuggerBundle.message("cppia.runner.no.executable"));
      }
      CppiaScriptBuild.scriptPath(getProject(), requireScriptBuildFile(), executable);
    }
    catch (ExecutionException e) {
      throw new RuntimeConfigurationError(StringUtil.notNullize(e.getMessage()));
    }
  }

  public @NotNull HaxeBuildFile requireScriptBuildFile() throws ExecutionException {
    if (scriptBuildFilePath.isBlank()) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.runner.no.script"));
    }
    return requireBuildFile(scriptBuildFilePath);
  }

  public @Nullable CppiaHostBuild hostBuild(boolean debug) throws ExecutionException {
    if (hostBuildFilePath.isBlank()) return null;
    return CppiaHostBuild.resolve(getProject(), requireBuildFile(hostBuildFilePath), hostArguments, debug);
  }

  public @Nullable Path executableOf(@Nullable CppiaHostBuild host) {
    if (!getExecutablePath().isBlank()) return super.resolveExecutableOrNull();
    return host != null ? host.executable() : null;
  }

  @Override
  public @Nullable Path resolveExecutableOrNull() {
    try {
      return launchedExecutable(false);
    }
    catch (ExecutionException e) {
      return null;
    }
  }

  private @Nullable Path launchedExecutable(boolean debug) throws ExecutionException {
    return executableOf(getExecutablePath().isBlank() ? hostBuild(debug) : null);
  }

  @Override
  protected @NotNull List<String> programParameters(@NotNull Path executable) throws ExecutionException {
    List<String> parameters = new ArrayList<>(super.programParameters(executable));
    if (parameters.stream().noneMatch(parameter -> parameter.contains(SCRIPT_VARIABLE))) return parameters;
    String script = CppiaScriptBuild.scriptPath(getProject(), requireScriptBuildFile(), executable).toString();
    parameters.replaceAll(parameter -> parameter.replace(SCRIPT_VARIABLE, script));
    return parameters;
  }

  public @NotNull List<String> sourceDirectories() {
    return buildFiles()
      .flatMap(buildFile -> HaxeReadActions.compute(
        () -> HaxeBuildClasspaths.sourceDirectories(getProject(), buildFile.file().getPath())).stream())
      .distinct()
      .toList();
  }

  @Override
  public GlobalSearchScope getSearchScope() {
    List<String> directories = new ArrayList<>(buildFiles()
      .map(buildFile -> HaxeBuildWorkDirectories.workDirectory(getProject(), buildFile.file()))
      .filter(Objects::nonNull)
      .toList());
    directories.addAll(sourceDirectories());
    return HaxeLaunchScopes.forDirectories(getProject(), directories);
  }

  private @NotNull Stream<HaxeBuildFile> buildFiles() {
    return Stream.of(scriptBuildFilePath, hostBuildFilePath)
      .filter(path -> !path.isBlank())
      .map(this::findBuildFile)
      .filter(Objects::nonNull);
  }

  private @NotNull HaxeBuildFile requireBuildFile(@NotNull String path) throws ExecutionException {
    HaxeBuildFile buildFile = findBuildFile(path);
    if (buildFile == null) {
      throw new ExecutionException(HaxeDebuggerBundle.message("cppia.runner.build.file.missing", path));
    }
    return buildFile;
  }

  private @Nullable HaxeBuildFile findBuildFile(@NotNull String path) {
    Path resolved = resolveAgainstModule(path);
    if (resolved == null) return null;
    String vfsPath = FileUtil.toSystemIndependentName(resolved.normalize().toString());
    return HaxeReadActions.compute(() -> HaxeBuildFileScanner.findBuildFile(getProject(), vfsPath));
  }

  @Override
  public void readExternal(@NotNull Element element) throws InvalidDataException {
    super.readExternal(element);
    hostBuildFilePath = orEmpty(JDOMExternalizerUtil.readField(element, HOST_BUILD_FILE));
    hostArguments = orEmpty(JDOMExternalizerUtil.readField(element, HOST_ARGUMENTS));
    scriptBuildFilePath = orEmpty(JDOMExternalizerUtil.readField(element, SCRIPT_BUILD_FILE));
  }

  @Override
  public void writeExternal(@NotNull Element element) throws WriteExternalException {
    super.writeExternal(element);
    JDOMExternalizerUtil.writeField(element, HOST_BUILD_FILE, hostBuildFilePath);
    JDOMExternalizerUtil.writeField(element, HOST_ARGUMENTS, hostArguments);
    JDOMExternalizerUtil.writeField(element, SCRIPT_BUILD_FILE, scriptBuildFilePath);
  }
}
