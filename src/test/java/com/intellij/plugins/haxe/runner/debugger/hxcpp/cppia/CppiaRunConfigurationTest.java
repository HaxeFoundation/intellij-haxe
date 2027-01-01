package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.execution.BeforeRunTask;
import com.intellij.execution.RunManager;
import com.intellij.execution.RunnerAndConfigurationSettings;
import com.intellij.execution.configurations.RuntimeConfigurationError;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess;
import com.intellij.plugins.haxe.HaxeCodeInsightFixtureTestCase;
import com.intellij.plugins.haxe.runner.HaxeRunConfigurationType;
import com.intellij.plugins.haxe.v2.buildtools.cppia.CppiaHostBuild;
import com.intellij.plugins.haxe.v2.runconfig.CppiaBuildBeforeRunTaskProvider;
import org.jdom.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Run configuration: cppia")
public class CppiaRunConfigurationTest extends HaxeCodeInsightFixtureTestCase {

  private static final String PROJECT_XML = """
    <project>
      <meta title="Demo" package="demo" version="1.0.0"/>
      <app main="Main" file="Demo" path="export"/>
      <source path="src"/>
      <haxelib name="lime"/>
    </project>""";

  @Override
  protected String getBasePath() {
    return "";
  }

  @Test
  @DisplayName("settings survive a round trip")
  public void testSettingsSurviveARoundTrip() throws Exception {
    CppiaRunConfiguration saved = newConfiguration();
    saved.setHostBuildFilePath("project.xml");
    saved.setHostArguments("-static -Dcppia_host");
    saved.setScriptBuildFilePath("script.hxml");
    saved.setExecutablePath("bin/Demo.exe");
    saved.setProgramArguments("${script} config.json");

    Element element = new Element("configuration");
    saved.writeExternal(element);
    CppiaRunConfiguration loaded = newConfiguration();
    loaded.readExternal(element);

    assertEquals("project.xml", loaded.getHostBuildFilePath());
    assertEquals("-static -Dcppia_host", loaded.getHostArguments());
    assertEquals("script.hxml", loaded.getScriptBuildFilePath());
    assertEquals("bin/Demo.exe", loaded.getExecutablePath());
    assertEquals("${script} config.json", loaded.getProgramArguments());
  }

  @Test
  @DisplayName("a new configuration builds host and script before launch and passes the script")
  public void testANewConfigurationBuildsHostAndScriptBeforeLaunchAndPassesTheScript() {
    CppiaConfigurationFactory factory = HaxeRunConfigurationType.getInstance().getFactory(CppiaConfigurationFactory.class);
    RunnerAndConfigurationSettings settings = RunManager.getInstance(getProject()).createConfiguration("demo", factory);
    CppiaRunConfiguration configuration = (CppiaRunConfiguration)settings.getConfiguration();

    List<BeforeRunTask<?>> steps = configuration.getBeforeRunTasks();
    assertEquals(1, steps.size());
    assertInstanceOf(CppiaBuildBeforeRunTaskProvider.Task.class, steps.getFirst());
    assertEquals(CppiaRunConfiguration.SCRIPT_VARIABLE, configuration.getProgramArguments());
  }

  @Test
  @DisplayName("Run and Debug build a Lime host into folders of their own")
  public void testRunAndDebugBuildALimeHostIntoFoldersOfTheirOwn() throws Exception {
    VirtualFile projectXml = myFixture.addFileToProject("project.xml", PROJECT_XML).getVirtualFile();
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setHostBuildFilePath(projectXml.getPath());
    configuration.setHostArguments("-Dcppia_host");

    CppiaHostBuild run = configuration.hostBuild(false);
    CppiaHostBuild debug = configuration.hostBuild(true);

    assertTrue(run.command().containsAll(List.of("build", "--app-path=export/cppia-run", "-Dcppia_host", "-Dscriptable")));
    assertFalse(run.command().contains("-debug"));
    assertTrue(debug.command().containsAll(List.of("--app-path=export/cppia-debug", "-debug", "--haxelib=intellij-hxcpp-debug-server")));
    assertTrue(run.executable().startsWith(exported(projectXml, "cppia-run")));
    assertTrue(debug.executable().startsWith(exported(projectXml, "cppia-debug")));
    assertTrue(run.executable().getFileName().toString().startsWith("Demo"));
  }

  @Test
  @DisplayName("an app path among the arguments wins")
  public void testAnAppPathAmongTheArgumentsWins() throws Exception {
    VirtualFile projectXml = myFixture.addFileToProject("project.xml", PROJECT_XML).getVirtualFile();
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setHostBuildFilePath(projectXml.getPath());
    configuration.setHostArguments("--app-path=hosts/mine");

    CppiaHostBuild host = configuration.hostBuild(true);

    assertFalse(host.command().contains("--app-path=export/cppia-debug"));
    assertTrue(host.executable().startsWith(Path.of(projectXml.getParent().getPath(), "hosts", "mine")));
  }

  @Test
  @DisplayName("an hxml host runs the executable hxcpp links")
  public void testAnHxmlHostRunsTheExecutableHxcppLinks() throws Exception {
    VirtualFile hxml = myFixture.addFileToProject("host.hxml", "-cp src\n-main demo.Host\n-cpp out/host\n").getVirtualFile();
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setHostBuildFilePath(hxml.getPath());

    CppiaHostBuild run = configuration.hostBuild(false);
    CppiaHostBuild debug = configuration.hostBuild(true);

    assertTrue(run.executable().getFileName().toString().matches("Host(\\.exe)?"));
    assertTrue(debug.executable().getFileName().toString().matches("Host-debug(\\.exe)?"));
    assertTrue(run.command().containsAll(List.of("-D", "scriptable")));
    assertTrue(debug.command().containsAll(List.of("-debug", "-lib", "intellij-hxcpp-debug-server")));
    assertFalse(run.isUpToDate(run.executable()));
  }

  @Test
  @DisplayName("a changed asset, and a build of the other mode, each need a host build")
  public void testAChangedAssetAndABuildOfTheOtherModeEachNeedAHostBuild(@TempDir Path directory) throws Exception {
    Path image = write(directory.resolve("assets/logo.txt"), "logo");
    Path projectXml = write(directory.resolve("project.xml"),
                            PROJECT_XML.replace("</project>", "<assets path=\"assets\"/></project>"));
    VfsRootAccess.allowRootAccess(getTestRootDisposable(), directory.toString());
    LocalFileSystem.getInstance().refreshAndFindFileByNioFile(projectXml);
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setHostBuildFilePath(projectXml.toString());
    CppiaHostBuild host = configuration.hostBuild(false);
    Path executable = write(host.executable(), "host");
    Path target = executable.getParent().getParent();
    write(target.resolve("haxe/release.hxml"), "-cp src");
    write(target.resolve("cppia-host.info"), "class Main");
    write(target.resolve("cppia-host.dump/cpp/dependencies.dump"), "");

    host.recordBuild(System.currentTimeMillis() + 5000, executable);
    assertTrue(host.isUpToDate(executable));

    Files.setLastModifiedTime(image, FileTime.fromMillis(System.currentTimeMillis() + 60_000));
    assertFalse(host.isUpToDate(executable));

    host.recordBuild(System.currentTimeMillis() + 120_000, executable);
    assertTrue(host.isUpToDate(executable));
    write(executable, "another build");
    assertFalse(host.isUpToDate(executable));

    host.recordBuild(System.currentTimeMillis() + 120_000, executable);
    host.forgetBuild();
    assertFalse(host.isUpToDate(executable));
  }

  @Test
  @DisplayName("a host that builds no C++ is reported")
  public void testAHostThatBuildsNoCppIsReported() {
    CppiaRunConfiguration configuration = configurationWithModule();
    configuration.setHostBuildFilePath(myFixture.addFileToProject("web.hxml", "-main Main\n-js out/main.js\n").getVirtualFile().getPath());
    configuration.setScriptBuildFilePath(addScript("-main Script\n"));

    RuntimeConfigurationError error = assertThrowsError(configuration);

    assertTrue(error.getLocalizedMessage().contains("web.hxml"));
  }

  @Test
  @DisplayName("a script that builds another target is reported")
  public void testAScriptThatBuildsAnotherTargetIsReported() {
    CppiaRunConfiguration configuration = configurationWithModule();
    configuration.setExecutablePath("host.exe");
    configuration.setScriptBuildFilePath(addScript("-main Script\n-js out/script.js\n"));

    RuntimeConfigurationError error = assertThrowsError(configuration);

    assertTrue(error.getLocalizedMessage().contains("script.hxml"));
  }

  @Test
  @DisplayName("the script variable names the script beside the host, or the hxml's own output")
  public void testTheScriptVariableNamesTheScriptBesideTheHostOrTheHxmlsOwnOutput() throws Exception {
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setProgramArguments("${script} --level 3");
    Path executable = Path.of("hosts", "Demo.exe").toAbsolutePath();

    configuration.setScriptBuildFilePath(addScript("-main Script\n"));
    assertEquals(List.of(executable.resolveSibling("script.cppia").toString(), "--level", "3"), configuration.programParameters(executable));

    configuration.setScriptBuildFilePath(
      myFixture.addFileToProject("named.hxml", "-main Script\n-cppia out/level.cppia\n").getVirtualFile().getPath());
    assertTrue(Path.of(configuration.programParameters(executable).getFirst()).endsWith(Path.of("out", "level.cppia")));
  }

  @Test
  @DisplayName("a complete configuration has no problem")
  public void testACompleteConfigurationHasNoProblem() throws Exception {
    CppiaRunConfiguration configuration = configurationWithModule();
    configuration.setHostBuildFilePath(myFixture.addFileToProject("host.hxml", "-main Host\n-cpp out/host\n").getVirtualFile().getPath());
    configuration.setScriptBuildFilePath(addScript("-main Script\n"));

    configuration.checkConfiguration();
  }

  private static Path write(Path file, String content) throws IOException {
    Files.createDirectories(file.getParent());
    return Files.writeString(file, content);
  }

  private String addScript(String content) {
    return myFixture.addFileToProject("script.hxml", content).getVirtualFile().getPath();
  }

  private static Path exported(VirtualFile projectXml, String folder) {
    return Path.of(projectXml.getParent().getPath(), "export", folder);
  }

  private static RuntimeConfigurationError assertThrowsError(CppiaRunConfiguration configuration) {
    try {
      configuration.checkConfiguration();
    }
    catch (RuntimeConfigurationError e) {
      return e;
    }
    catch (Exception e) {
      throw new AssertionError(e);
    }
    throw new AssertionError("no problem was reported");
  }

  private CppiaRunConfiguration configurationWithModule() {
    CppiaRunConfiguration configuration = newConfiguration();
    configuration.setModule(getModule());
    return configuration;
  }

  private CppiaRunConfiguration newConfiguration() {
    HaxeRunConfigurationType type = HaxeRunConfigurationType.getInstance();
    return new CppiaRunConfiguration("cppia", getProject(), new CppiaConfigurationFactory(type));
  }
}
