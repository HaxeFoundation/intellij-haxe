package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.application.options.ModulesComboBox;
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.TextFieldWithBrowseButton;
import com.intellij.openapi.util.io.FileUtil;
import com.intellij.plugins.haxe.runner.debugger.dap.ide.DapExecutableRunConfigurationEditorBase;
import com.intellij.plugins.haxe.util.ui.HaxeDialogHints;
import com.intellij.plugins.haxe.util.ui.HaxePathFieldChoosers;
import com.intellij.plugins.haxe.runner.debugger.hxcpp.HaxelibStatusRow;
import com.intellij.plugins.haxe.v2.buildtools.HaxeDebugAdditions;
import com.intellij.ui.components.ActionLink;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBTextField;
import org.jetbrains.annotations.NotNull;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextPane;

public class CppiaRunConfigurationEditor extends DapExecutableRunConfigurationEditorBase<CppiaRunConfiguration> {

  private JPanel panel;
  private ModulesComboBox moduleCombo;
  private TextFieldWithBrowseButton hostBuildFileField;
  private JBTextField hostArgumentsField;
  private JTextPane hostHintArea;
  private TextFieldWithBrowseButton executableField;
  private JTextPane executableHintArea;
  private TextFieldWithBrowseButton scriptBuildFileField;
  private JTextPane scriptHintArea;
  private JBTextField programArgumentsField;
  private JTextPane programArgumentsHintArea;
  private TextFieldWithBrowseButton workingDirectoryField;
  private JTextPane workingDirectoryHintArea;
  private JBLabel serverLibStatusLabel;
  private ActionLink installServerLibLink;

  private final HaxelibStatusRow serverLibRow;

  public CppiaRunConfigurationEditor(Project project) {
    super(project);
    wireCommonChoosers();
    HaxePathFieldChoosers.browseInto(project, hostBuildFileField, FileChooserDescriptorFactory.singleFile());
    HaxePathFieldChoosers.browseInto(project, scriptBuildFileField, FileChooserDescriptorFactory.singleFile());
    HaxeDialogHints.style(hostHintArea);
    HaxeDialogHints.style(executableHintArea);
    HaxeDialogHints.style(scriptHintArea);
    HaxeDialogHints.style(programArgumentsHintArea);
    HaxeDialogHints.style(workingDirectoryHintArea);
    serverLibRow = new HaxelibStatusRow(project, HaxeDebugAdditions.HXCPP_DEBUG_SERVER_LIB, serverLibStatusLabel, installServerLibLink);
  }

  @Override
  protected ModulesComboBox moduleCombo() {
    return moduleCombo;
  }

  @Override
  protected TextFieldWithBrowseButton executableField() {
    return executableField;
  }

  @Override
  protected TextFieldWithBrowseButton workingDirectoryField() {
    return workingDirectoryField;
  }

  @Override
  protected JBTextField programArgumentsField() {
    return programArgumentsField;
  }

  @Override
  protected void resetEditorFrom(@NotNull CppiaRunConfiguration configuration) {
    resetCommon(configuration);
    hostBuildFileField.setText(FileUtil.toSystemDependentName(configuration.getHostBuildFilePath()));
    hostArgumentsField.setText(configuration.getHostArguments());
    scriptBuildFileField.setText(FileUtil.toSystemDependentName(configuration.getScriptBuildFilePath()));
    serverLibRow.refresh();
  }

  @Override
  protected void applyEditorTo(@NotNull CppiaRunConfiguration configuration) {
    applyCommon(configuration);
    configuration.setHostBuildFilePath(FileUtil.toSystemIndependentName(hostBuildFileField.getText().trim()));
    configuration.setHostArguments(hostArgumentsField.getText().trim());
    configuration.setScriptBuildFilePath(FileUtil.toSystemIndependentName(scriptBuildFileField.getText().trim()));
  }

  @Override
  protected @NotNull JComponent createEditor() {
    return panel;
  }
}
