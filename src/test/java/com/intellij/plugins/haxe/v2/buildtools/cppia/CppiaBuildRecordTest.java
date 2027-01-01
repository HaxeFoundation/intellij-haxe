package com.intellij.plugins.haxe.v2.buildtools.cppia;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Cppia: record of a host build")
public class CppiaBuildRecordTest {

  private static final long STARTED_AT = 1_700_000_000_000L;
  private static final List<String> COMMAND = List.of("haxelib", "run", "lime", "build");

  @TempDir
  Path directory;

  @Test
  @DisplayName("a stored record covers the same command, inputs and outputs")
  public void testAStoredRecordCoversTheSameCommandInputsAndOutputs() throws IOException {
    Path source = file("Main.hx", STARTED_AT - 1000);
    Path executable = file("Host.exe", STARTED_AT + 1000);

    CppiaBuildRecord record = stored(source, executable);

    assertTrue(record.covers(COMMAND, List.of(executable)));
    assertEquals(List.of(source), record.inputs());
  }

  @Test
  @DisplayName("another command, a newer input and a deleted input each need a build")
  public void testAnotherCommandANewerInputAndADeletedInputEachNeedABuild() throws IOException {
    Path source = file("Main.hx", STARTED_AT - 1000);
    Path executable = file("Host.exe", STARTED_AT + 1000);
    CppiaBuildRecord record = stored(source, executable);

    assertFalse(record.covers(List.of("haxelib", "run", "lime", "build", "-debug"), List.of(executable)));
    Files.setLastModifiedTime(source, FileTime.fromMillis(STARTED_AT + 1000));
    assertFalse(record.covers(COMMAND, List.of(executable)));
    Files.delete(source);
    assertFalse(record.covers(COMMAND, List.of(executable)));
  }

  @Test
  @DisplayName("an executable another build replaced, or that is gone, needs a build")
  public void testAnExecutableAnotherBuildReplacedOrThatIsGoneNeedsABuild() throws IOException {
    Path executable = file("Host.exe", STARTED_AT + 1000);
    CppiaBuildRecord record = stored(file("Main.hx", STARTED_AT - 1000), executable);

    Files.setLastModifiedTime(executable, FileTime.fromMillis(STARTED_AT + 5000));
    assertFalse(record.covers(COMMAND, List.of(executable)));
    Files.delete(executable);
    assertFalse(record.covers(COMMAND, List.of(executable)));
  }

  @Test
  @DisplayName("a missing or damaged record is none")
  public void testAMissingOrDamagedRecordIsNone() throws IOException {
    Path damaged = directory.resolve("damaged.build");
    Files.write(damaged, List.of("not a time"));

    assertNull(CppiaBuildRecord.read(directory.resolve("missing.build")));
    assertNull(CppiaBuildRecord.read(damaged));
  }

  @Test
  @DisplayName("sources come from the compiler's dependency lists, without generated ones")
  public void testSourcesComeFromTheCompilersDependencyListsWithoutGeneratedOnes() throws IOException {
    Path main = file("my src/Main.hx", STARTED_AT);
    Path shape = file("my src/IShape.hx", STARTED_AT);
    Path macro = file("macros/Build.hx", STARTED_AT);
    Path generated = file("out/haxe/ApplicationMain.hx", STARTED_AT);
    dependencies("cpp", main + ":", "\t" + shape, "\t" + directory.resolve("Deleted.hx"), generated + ":", "\t" + main);
    dependencies("macro", macro + ":");

    Set<Path> sources = CppiaBuildRecord.compiledSources(directory.resolve("dump"), directory.resolve("out/haxe"));

    assertEquals(Set.of(main, shape, macro), sources);
  }

  private void dependencies(String platform, String... lines) throws IOException {
    Path file = directory.resolve("dump").resolve(platform).resolve("dependencies.dump");
    Files.createDirectories(file.getParent());
    Files.write(file, List.of(lines));
  }

  private CppiaBuildRecord stored(Path input, Path output) throws IOException {
    Path file = directory.resolve("host.build");
    CppiaBuildRecord.of(STARTED_AT, COMMAND, List.of(output), List.of(input)).write(file);
    return CppiaBuildRecord.read(file);
  }

  private Path file(String name, long modifiedAt) throws IOException {
    Path file = directory.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, "");
    Files.setLastModifiedTime(file, FileTime.fromMillis(modifiedAt));
    return file;
  }
}
