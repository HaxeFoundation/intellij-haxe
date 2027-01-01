package com.intellij.plugins.haxe.v2.runconfig;

import com.intellij.build.BuildDescriptor;
import com.intellij.build.BuildViewManager;
import com.intellij.build.DefaultBuildDescriptor;
import com.intellij.build.process.BuildProcessHandler;
import com.intellij.build.progress.BuildProgress;
import com.intellij.build.progress.BuildProgressDescriptor;
import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.KillableColoredProcessHandler;
import com.intellij.execution.process.ProcessEvent;
import com.intellij.execution.process.ProcessListener;
import com.intellij.execution.process.ProcessOutputType;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.v2.buildtools.HaxeToolCommandLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.OutputStream;
import java.util.List;
import java.util.Objects;

final class HaxeBuildViewRuns {

  private HaxeBuildViewRuns() {
  }

  /**
   * Runs the compile with its output streamed into the Build tool window
   * (activated on start) - it runs before the launch, and without visible
   * output a native build's minutes of compilation look like a hang.
   */
  static boolean run(@NotNull Project project,
                     @NotNull String containerId,
                     @NotNull List<String> command,
                     @NotNull String workDirectory,
                     @NotNull String title) {
    KillableColoredProcessHandler handler;
    try {
      GeneralCommandLine commandLine = HaxeToolCommandLines.interactive(project, containerId, command, workDirectory);
      handler = new KillableColoredProcessHandler(commandLine);
    }
    catch (ExecutionException e) {
      HaxeActionBeforeRunTaskProvider.notifyFailure(project, StringUtil.notNullize(e.getMessage()));
      return false;
    }

    BuildProgress<BuildProgressDescriptor> progress = BuildViewManager.createBuildProgress(project);
    // the root progress takes its id FROM the descriptor - progress.getId()
    // asserts before start(), so the build id must be our own object
    DefaultBuildDescriptor buildDescriptor =
      new DefaultBuildDescriptor(new Object(), title, workDirectory, System.currentTimeMillis());
    buildDescriptor.setActivateToolWindowWhenAdded(true);
    // surfacing the compile as the build's process handler enables the Build
    // view's Stop action - the escape hatch when a compile hangs (e.g. on a
    // wedged compilation server connection), hence the hard kill below
    buildDescriptor.withProcessHandler(new CompileProcessHandler(handler, title), null);
    progress.start(descriptorFor(title, buildDescriptor));

    // the process handler announces the command line as its first output -
    // printing it manually doubles the line
    handler.addProcessListener(new ProcessListener() {
      @Override
      public void onTextAvailable(@NotNull ProcessEvent event, @NotNull Key outputType) {
        ProcessOutputType type = outputType instanceof ProcessOutputType outputKind ? outputKind : ProcessOutputType.STDOUT;
        progress.output(event.getText(), type);
      }
    });
    handler.startNotify();
    // a cancelled wait (the launch's progress cancelled) must not leave the compiler running
    if (!handler.waitFor()) {
      handler.killProcess();
    }
    int exitCode = Objects.requireNonNullElse(handler.getExitCode(), -1);
    if (exitCode != 0) {
      String failure = HaxeDebuggerBundle.message("haxe.before.run.failed", String.valueOf(exitCode));
      progress.fail(System.currentTimeMillis(), failure);
      return false;
    }
    progress.finish();
    return true;
  }

  /** Adapts the compiler process to the Build view: its Stop action kills the underlying process outright. */
  private static final class CompileProcessHandler extends BuildProcessHandler {
    private final KillableColoredProcessHandler delegate;
    private final String executionName;

    CompileProcessHandler(@NotNull KillableColoredProcessHandler delegate, @NotNull String executionName) {
      this.delegate = delegate;
      this.executionName = executionName;
      delegate.addProcessListener(new ProcessListener() {
        @Override
        public void processTerminated(@NotNull ProcessEvent event) {
          notifyProcessTerminated(event.getExitCode());
        }
      });
    }

    @Override
    public String getExecutionName() {
      return executionName;
    }

    @Override
    protected void destroyProcessImpl() {
      delegate.killProcess();
    }

    @Override
    protected void detachProcessImpl() {
      delegate.detachProcess();
      notifyProcessDetached();
    }

    @Override
    public boolean detachIsDefault() {
      return false;
    }

    /** Console input reaches the compiler's stdin, so prompts can be answered. */
    @Override
    public @Nullable OutputStream getProcessInput() {
      return delegate.getProcessInput();
    }
  }

  @NotNull
  private static BuildProgressDescriptor descriptorFor(@NotNull String title,
                                                       @NotNull DefaultBuildDescriptor buildDescriptor) {
    return new BuildProgressDescriptor() {
      @Override
      public @NotNull String getTitle() {
        return title;
      }

      @Override
      public @NotNull BuildDescriptor getBuildDescriptor() {
        return buildDescriptor;
      }
    };
  }
}
