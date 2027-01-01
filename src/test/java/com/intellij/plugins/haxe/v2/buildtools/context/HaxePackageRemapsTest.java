package com.intellij.plugins.haxe.v2.buildtools.context;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.HaxeCodeInsightFixtureTestCase;
import com.intellij.plugins.haxe.ide.HaxeInspectionTestTools;
import com.intellij.plugins.haxe.v2.buildtools.HaxeContainers;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeEnvironmentStore;
import com.intellij.psi.PsiFile;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.testFramework.PlatformTestUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Build tools: package remaps")
public class HaxePackageRemapsTest extends HaxeCodeInsightFixtureTestCase {
  private static final String PLAIN_BUILD = """
    -cp .
    -main Main
    --interp
    """;
  private static final String REMAPPED_BUILD = PLAIN_BUILD + "--remap flash:openfl\n";

  private static final List<String> MIXED_NAMES = List.of(
    "openflGlow = flashGlow;",
    "flashGlow = openflGlow;",
    "var p:openfl.geom.Point = flashPoint();",
    "takesOpenfl(flashPoint());",
    "takesVector(flashVector);");
  private static final List<String> SAME_NAMES = List.of(
    "var p = flashPoint(); var x:Float = p.x;",
    "var g:flash.filters.GlowFilter = flashGlow;",
    "var g:openfl.filters.GlowFilter = openflGlow;",
    "openflGlow = cast flashGlow;");

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    useHaxeToolkit();
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    for (String root : List.of("flash", "openfl")) {
      myFixture.addFileToProject(root + "/geom/Point.hx", "package " + root + ".geom; class Point { public var x:Float; public function new() {} }");
      myFixture.addFileToProject(root + "/filters/GlowFilter.hx", "package " + root + ".filters; class GlowFilter { public function new() {} }");
      myFixture.addFileToProject(root + "/Vector.hx", "package " + root + "; class Vector<T> { public function new() {} }");
    }
    myFixture.addFileToProject("flash/system/OnlyFlash.hx", "package flash.system; class OnlyFlash { public function new() {} }");
  }

  @Test
  @DisplayName("a remapped package names the types of its target")
  public void testARemappedPackageNamesTheTypesOfItsTarget() {
    myFixture.addFileToProject("build.hxml", REMAPPED_BUILD);

    for (String statement : MIXED_NAMES) assertEquals(List.of(), errorsIn(statement), statement);
    for (String statement : SAME_NAMES) assertEquals(List.of(), errorsIn(statement), statement);
    assertEquals(List.of(), errorsInFile("class Main { static function f(p:flash.geom.Point):openfl.geom.Point { return p; } }"));
  }

  @Test
  @DisplayName("without the remap the two packages stay apart")
  public void testWithoutTheRemapTheTwoPackagesStayApart() {
    myFixture.addFileToProject("build.hxml", PLAIN_BUILD);

    for (String statement : MIXED_NAMES) assertEquals(1, errorsIn(statement).size(), statement);
    for (String statement : SAME_NAMES) assertEquals(List.of(), errorsIn(statement), statement);
  }

  @Test
  @DisplayName("imports follow the remap")
  public void testImportsFollowTheRemap() {
    myFixture.addFileToProject("build.hxml", REMAPPED_BUILD);

    for (String imported : List.of("flash.geom.Point", "flash.geom.*")) {
      String source = "import " + imported + "; class Main { static function f(p:Point):openfl.geom.Point { return p; } }";
      assertEquals(List.of(), errorsInFile(source), imported);
    }
    assertEquals(List.of(), errorsInFile("import flash.geom.Point as P; class Main { static function f(p:P):openfl.geom.Point { return p; } }"));
    assertEquals(1, errorsInFile("import flash.geom.Point; class Main { static var v:openfl.filters.GlowFilter = new Point(); }").size());
  }

  @Test
  @DisplayName("a type only the remapped package has still resolves, although the compiler does not find it")
  public void testATypeOnlyTheRemappedPackageHasStillResolves() {
    myFixture.addFileToProject("build.hxml", REMAPPED_BUILD);

    assertEquals(List.of(), errorsInFile("import flash.system.OnlyFlash; class Main { static var only:OnlyFlash = new OnlyFlash(); }"));
  }

  @Test
  @DisplayName("an edit of the build file moves what is already resolved")
  public void testAnEditOfTheBuildFileMovesWhatIsAlreadyResolved() throws IOException {
    VirtualFile build = myFixture.addFileToProject("build.hxml", PLAIN_BUILD).getVirtualFile();
    String source = "import flash.geom.Point; class Main { static function f(p:Point):openfl.geom.Point { return p; } }";
    PsiFile main = myFixture.addFileToProject("Main.hx", source);
    myFixture.openFileInEditor(main.getVirtualFile());
    assertEquals(1, errorsInEditor().size());

    WriteAction.runAndWait(() -> VfsUtil.saveText(build, REMAPPED_BUILD));
    PlatformTestUtil.waitWithEventsDispatching("the remap must apply", () -> errorsInEditor().isEmpty(), 20);

    WriteAction.runAndWait(() -> VfsUtil.saveText(build, PLAIN_BUILD));
    PlatformTestUtil.waitWithEventsDispatching("the remap must be gone", () -> errorsInEditor().size() == 1, 20);
  }

  @Test
  @DisplayName("a Build command choosing another build moves what is already resolved")
  public void testABuildCommandChoosingAnotherBuildMovesWhatIsAlreadyResolved() {
    myFixture.addFileToProject("a.hxml", PLAIN_BUILD.replace("-main Main\n", ""));
    VirtualFile remapped = myFixture.addFileToProject("b.hxml", REMAPPED_BUILD.replace("-main Main\n", "")).getVirtualFile();
    String source = "import flash.geom.Point; class Main { static function f(p:Point):openfl.geom.Point { return p; } }";
    PsiFile main = myFixture.addFileToProject("Main.hx", source);
    myFixture.openFileInEditor(main.getVirtualFile());
    assertEquals(1, errorsInEditor().size());

    PsiModificationTracker psiChanges = PsiModificationTracker.getInstance(getProject());
    long before = psiChanges.getModificationCount();
    HaxeEnvironmentStore.CompileCommand command = new HaxeEnvironmentStore.CompileCommand(remapped.getPath(), null, "");
    HaxeEnvironmentStore.getInstance(getProject()).setCompileCommand(HaxeContainers.containerIdFor(getProject(), remapped), command);

    PlatformTestUtil.waitWithEventsDispatching("the PSI caches must drop", () -> psiChanges.getModificationCount() != before, 20);
    assertEquals(List.of(), errorsInEditor());
  }

  private List<String> errorsIn(String statement) {
    return errorsInFile("""
      class Main {
        static var openflGlow:openfl.filters.GlowFilter;
        static var flashGlow:flash.filters.GlowFilter;
        static var flashVector:flash.Vector<String>;
        static function flashPoint():flash.geom.Point { return new flash.geom.Point(); }
        static function takesOpenfl(p:openfl.geom.Point) {}
        static function takesVector(v:openfl.Vector<String>) {}
        static function main() {
          %s
        }
      }
      """.formatted(statement));
  }

  private List<String> errorsInFile(String source) {
    myFixture.configureByText("Main.hx", source);
    return errorsInEditor();
  }

  private List<String> errorsInEditor() {
    return myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
  }
}
