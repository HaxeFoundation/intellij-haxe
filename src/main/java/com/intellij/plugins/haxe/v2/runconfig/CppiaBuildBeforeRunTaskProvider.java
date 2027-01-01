package com.intellij.plugins.haxe.v2.runconfig;

import com.intellij.execution.BeforeRunTask;
import com.intellij.execution.BeforeRunTaskProvider;
import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.execution.executors.DefaultDebugExecutor;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.openapi.actionSystem.DataContext;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia.CppiaRunConfiguration;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFile;
import com.intellij.plugins.haxe.v2.buildtools.HaxeCompileCommands;
import com.intellij.plugins.haxe.v2.buildtools.HaxeDebugAdditions.Debugger;
import com.intellij.plugins.haxe.v2.buildtools.HaxeProjectTrust;
import com.intellij.plugins.haxe.v2.buildtools.HaxeUnsavedDocuments;
import com.intellij.plugins.haxe.v2.buildtools.cppia.CppiaHostBuild;
import com.intellij.plugins.haxe.v2.buildtools.cppia.CppiaScriptBuild;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeEnvironmentStore;
import icons.HaxeIcons;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;
import java.nio.file.Path;
import java.util.List;

public final class CppiaBuildBeforeRunTaskProvider extends BeforeRunTaskProvider<CppiaBuildBeforeRunTaskProvider.Task> {

  public static final Key<Task> ID = Key.create("HaxeCppiaBuildBeforeRun");

  public static final class Task extends BeforeRunTask<Task> {

    public Task() {
      super(ID);
      setEnabled(true);
    }
  }

  @Override
  public Key<Task> getId() {
    return ID;
  }

  @Override
  public String getName() {
    return HaxeDebuggerBundle.message("cppia.before.run.name");
  }

  @Override
  public Icon getIcon() {
    return HaxeIcons.HAXE_LOGO;
  }

  @Override
  public @Nullable Task createTask(@NotNull RunConfiguration configuration) {
    return configuration instanceof CppiaRunConfiguration ? new Task() : null;
  }

  @Override
  public boolean canExecuteTask(@NotNull RunConfiguration configuration, @NotNull Task task) {
    return configuration instanceof CppiaRunConfiguration;
  }

  @Override
  public boolean executeTask(@NotNull DataContext context,
                             @NotNull RunConfiguration configuration,
                             @NotNull ExecutionEnvironment environment,
                             @NotNull Task task) {
    Project project = configuration.getProject();
    if (!HaxeProjectTrust.isTrusted(project)) {
      HaxeActionBeforeRunTaskProvider.notifyFailure(project, HaxeDebuggerBundle.message("haxe.before.run.untrusted"));
      return false;
    }
    HaxeUnsavedDocuments.saveAll();
    boolean debug = DefaultDebugExecutor.EXECUTOR_ID.equals(environment.getExecutor().getId());
    try {
      return build(project, (CppiaRunConfiguration)configuration, debug);
    }
    catch (ExecutionException e) {
      HaxeActionBeforeRunTaskProvider.notifyFailure(project, StringUtil.notNullize(e.getMessage()));
      return false;
    }
  }

  private static boolean build(@NotNull Project project, @NotNull CppiaRunConfiguration configuration, boolean debug)
    throws ExecutionException {
    HaxeBuildFile scriptFile = configuration.requireScriptBuildFile();
    CppiaHostBuild host = configuration.hostBuild(debug);
    Path executable = configuration.executableOf(host);
    if (host != null && !buildHost(project, host, executable)) return false;

    CppiaScriptBuild script = CppiaScriptBuild.prepare(project, scriptFile, host, executable, debug);
    String title = HaxeDebuggerBundle.message("cppia.before.run.script.title", scriptFile.file().getName());
    return run(project, script.containerId(), script.command(), script.workDirectory(), title);
  }

  private static boolean buildHost(@NotNull Project project, @NotNull CppiaHostBuild host, @Nullable Path executable)
    throws ExecutionException {
    if (host.isUpToDate(executable)) return true;
    if (!HaxeActionBeforeRunTaskProvider.ensureHxcppDebugServerInstalled(project, host.command(), Debugger.DEFAULT)) return false;
    host.forgetBuild();
    long startedAt = System.currentTimeMillis();
    String title = HaxeDebuggerBundle.message("cppia.before.run.host.title", host.buildFile().file().getName());
    if (!run(project, host.containerId(), host.command(), host.workDirectory(), title)) return false;
    host.recordBuild(startedAt, executable);
    return true;
  }

  private static boolean run(@NotNull Project project,
                             @NotNull String containerId,
                             @NotNull List<String> command,
                             @NotNull String workDirectory,
                             @NotNull String title) {
    String environmentSdk = HaxeEnvironmentStore.getInstance(project).getSdkName(containerId);
    boolean eligible = HaxeCompileCommands.connectEligible(project, environmentSdk, command);
    List<String> connected = HaxeCompileCommands.connectIfEnabled(project, containerId, eligible, command);
    return HaxeBuildViewRuns.run(project, containerId, connected, workDirectory, title);
  }
}
