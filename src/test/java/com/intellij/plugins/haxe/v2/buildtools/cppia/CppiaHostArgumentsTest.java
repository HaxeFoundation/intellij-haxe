package com.intellij.plugins.haxe.v2.buildtools.cppia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Cppia: host arguments reused for the script")
public class CppiaHostArgumentsTest {

  private static final Path DIRECTORY = Path.of("project").toAbsolutePath();

  @Test
  @DisplayName("class paths, libraries, defines and macros stay in order")
  public void testClassPathsLibrariesDefinesAndMacrosStayInOrder() {
    List<String> host = List.of("-lib", "hscript", "-cp", "src", "-D", "steam=1", "--macro", "include('haxe.ds')", "-dce", "no", "-debug");

    assertEquals(
      List.of("-lib", "hscript", "-cp", inProject("src"), "-D", "steam=1", "--macro", "include('haxe.ds')", "-dce", "no", "-debug"),
      forScript(host));
  }

  @Test
  @DisplayName("target, main class and host defines are dropped")
  public void testTargetMainClassAndHostDefinesAreDropped() {
    List<String> host = List.of(
      "-main", "Host", "-cp", "src", "-cpp", "out", "-D", "scriptable", "-D", "dll_export=host.info", "-D", "no-compilation",
      "-D", "dump-dependencies", "-D", "dump-path=out/dump", "--no-output", "--connect", "6000", "-resource", "logo.png@logo", "-D", "desktop");

    assertEquals(List.of("-cp", inProject("src"), "-D", "desktop"), forScript(host));
  }

  @Test
  @DisplayName("a script compiled in another folder still sees the host's folder")
  public void testAScriptCompiledInAnotherFolderStillSeesTheHostsFolder() {
    List<String> arguments =
      CppiaHostArguments.forScript(List.of("-cp", "../engine", "-D", "a=b"), DIRECTORY, DIRECTORY.resolve("script"));

    assertEquals(List.of("-cp", slashed(DIRECTORY), "-cp", slashed(DIRECTORY.resolveSibling("engine")), "-D", "a=b"), arguments);
  }

  @Test
  @DisplayName("class paths follow the arguments' own work directory")
  public void testClassPathsFollowTheArgumentsOwnWorkDirectory() {
    List<String> arguments = CppiaHostArguments.withAbsoluteClassPaths(List.of("--cwd", "level", "-cp", "src"), DIRECTORY);

    assertEquals(List.of("--cwd", "level", "-cp", inProject("level/src")), arguments);
  }

  @Test
  @DisplayName("each flag starts a line with its value")
  public void testEachFlagStartsALineWithItsValue() {
    List<String> lines = CppiaHostArguments.asHxmlLines(
      List.of("-cp", "my src", "-debug", "-D", "a=b", "pack.Extra", "pack.More", "-cppia", "out/script.cppia"));

    assertEquals(List.of("-cp my src", "-debug", "-D a=b", "pack.Extra", "pack.More", "-cppia out/script.cppia"), lines);
  }

  private static String inProject(String path) {
    return slashed(DIRECTORY.resolve(path));
  }

  private static String slashed(Path path) {
    return path.toString().replace('\\', '/');
  }

  private static List<String> forScript(List<String> hostArguments) {
    return CppiaHostArguments.forScript(hostArguments, DIRECTORY, DIRECTORY);
  }
}
