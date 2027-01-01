package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.runner.debugger.dap.ide.DapDebugRunnerBase;
import com.intellij.plugins.haxe.runner.debugger.hxcpp.intellij.HxcppIntellijBackend;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

public class CppiaDebugRunner extends DapDebugRunnerBase<CppiaRunConfiguration, HxcppIntellijBackend> {

  @NotNull
  @Override
  public String getRunnerId() {
    return "HaxeCppiaDebugRunner";
  }

  @Override
  protected Class<CppiaRunConfiguration> configurationClass() {
    return CppiaRunConfiguration.class;
  }

  @Override
  protected void validate(CppiaRunConfiguration configuration) throws ExecutionException {
    configuration.requireModule();
    configuration.createCommandLine(true);
  }

  @Override
  protected HxcppIntellijBackend createBackend(CppiaRunConfiguration configuration) throws ExecutionException {
    try {
      return new HxcppIntellijBackend(HxcppIntellijBackend.DEFAULT_CONNECT_TIMEOUT_MILLIS, configuration.sourceDirectories());
    }
    catch (IOException e) {
      throw new ExecutionException(HaxeDebuggerBundle.message("hxcpp.intellij.runner.listen.failed", e.getMessage()), e);
    }
  }

  @Override
  protected GeneralCommandLine createCommandLine(CppiaRunConfiguration configuration, HxcppIntellijBackend backend)
    throws ExecutionException {
    return backend.withDebuggeeEnvironment(configuration.createCommandLine(true));
  }
}
