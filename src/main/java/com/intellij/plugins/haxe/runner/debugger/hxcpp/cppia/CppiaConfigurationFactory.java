package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.execution.BeforeRunTask;
import com.intellij.execution.configurations.ConfigurationFactory;
import com.intellij.execution.configurations.ConfigurationType;
import com.intellij.execution.configurations.RunConfiguration;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.plugins.haxe.HaxeDebuggerBundle;
import com.intellij.plugins.haxe.v2.runconfig.CppiaBuildBeforeRunTaskProvider;
import icons.HaxeIcons;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;

public class CppiaConfigurationFactory extends ConfigurationFactory {

  public CppiaConfigurationFactory(ConfigurationType type) {
    super(type);
  }

  @Override
  @NotNull
  public String getName() {
    return HaxeDebuggerBundle.message("cppia.runner.configuration.name");
  }

  @Override
  public Icon getIcon() {
    return HaxeIcons.DEBUGGER_HXCPP;
  }

  @Override
  public @NotNull RunConfiguration createTemplateConfiguration(@NotNull Project project) {
    CppiaRunConfiguration configuration =
      new CppiaRunConfiguration(HaxeDebuggerBundle.message("cppia.runner.configuration.name"), project, this);
    configuration.setProgramArguments(CppiaRunConfiguration.SCRIPT_VARIABLE);
    return configuration;
  }

  @Override
  public void configureBeforeRunTaskDefaults(Key<? extends BeforeRunTask> providerId, BeforeRunTask task) {
    task.setEnabled(CppiaBuildBeforeRunTaskProvider.ID.equals(providerId));
  }

  @Override
  public @NotNull @NonNls String getId() {
    return "Cppia Application";
  }
}
