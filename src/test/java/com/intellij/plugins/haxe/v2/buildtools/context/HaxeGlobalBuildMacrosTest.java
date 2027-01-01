package com.intellij.plugins.haxe.v2.buildtools.context;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeCodeInsightFixtureTestCase;
import com.intellij.plugins.haxe.ide.HaxeInspectionTestTools;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import com.intellij.plugins.haxe.v2.buildtools.context.HaxeGlobalBuildMacros.Target;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Build tools: build macros added by a build file")
public class HaxeGlobalBuildMacrosTest extends HaxeCodeInsightFixtureTestCase {
  private static final String BUILD = """
    -cp .
    -main Main
    --interp
    """;
  private static final String GLOBAL_BUILD_MACRO = "--macro addGlobalMetadata('phys', '@:build(Compat.build())', true, true, false)\n";
  private static final String OVERRIDE_OF_GENERATED = """
    class Main extends phys.Listener {
      override public function BeginContact():Void {}
    }
    """;

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    useHaxeToolkit();
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    myFixture.addFileToProject("phys/Listener.hx", "package phys; class Listener { public function new() {} public function beginContact():Void {} }");
  }

  @Test
  @DisplayName("a method the macro may add can be overridden")
  public void testAMethodTheMacroMayAddCanBeOverridden() {
    myFixture.addFileToProject("build.hxml", BUILD + GLOBAL_BUILD_MACRO);
    assertEquals(List.of(), errorsIn(OVERRIDE_OF_GENERATED));
  }

  @Test
  @DisplayName("without the macro the override is an error")
  public void testWithoutTheMacroTheOverrideIsAnError() {
    myFixture.addFileToProject("build.hxml", BUILD);
    assertEquals(List.of("Overriding nothing"), errorsIn(OVERRIDE_OF_GENERATED));
  }

  @Test
  @DisplayName("a macro in the source may add the build macro too")
  public void testAMacroInTheSourceMayAddTheBuildMacro() {
    myFixture.addFileToProject("Gaps.hx", """
      class Gaps {
        #if macro
        public static function register():Void {
          haxe.macro.Compiler.addGlobalMetadata("phys.Listener",
            "@:build(Compat.build())", false, true, false);
        }
        #end
      }
      """);
    myFixture.addFileToProject("build.hxml", BUILD);
    assertEquals(List.of(), errorsIn(OVERRIDE_OF_GENERATED));
    myFixture.addFileToProject("phys/Other.hx", "package phys; class Other { public function new() {} }");
    assertEquals(List.of("Overriding nothing"), errorsIn(OVERRIDE_OF_GENERATED.replace("phys.Listener", "phys.Other")));
  }

  @Test
  @DisplayName("a class the build runs as a macro may use what only macros see")
  public void testAClassTheBuildRunsAsAMacro() {
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
    myFixture.addFileToProject("Gaps.hx", "class Gaps { #if macro public static function register():Void {} #end }");
    myFixture.addFileToProject("build.hxml", BUILD + "--macro init.Setup.run()\n");
    String source = "package init; class %s { public static function run():Void { Gaps.register(); } }";
    assertEquals(List.of("Unresolved symbol (compile-time macros used)"), problemsWith("init/Setup.hx", source.formatted("Setup")));
    assertEquals(List.of("Unresolved symbol"), problemsWith("init/Other.hx", source.formatted("Other")));
  }

  @Test
  @DisplayName("the calls that add a build macro name their targets")
  public void testTheCallsThatAddABuildMacroNameTheirTargets() {
    assertEquals(List.of(new Target("a.b", true)), HaxeGlobalBuildMacros.targetsOf("addGlobalMetadata('a.b', '@:build(M.build())')"));
    assertEquals(List.of(new Target("a.b", true)),
                 HaxeGlobalBuildMacros.targetsOf("haxe.macro.Compiler.addGlobalMetadata(\"a.b\", \"@:build(M.build('x', 1))\", true, true)"));
    assertEquals(List.of(new Target("", false)), HaxeGlobalBuildMacros.targetsOf("addGlobalMetadata('', '@:build(M.build(\\'x\\'))', false)"));
    assertEquals(List.of(new Target("a.B", false)), HaxeGlobalBuildMacros.targetsOf("addMetadata('@:build(M.build())', 'a.B')"));
    for (String other : List.of("addGlobalMetadata('a', '@:build(M.build())', true, false, true)", "addGlobalMetadata('a', '@:keep')",
                                "addMetadata('@:build(M.build())', 'a.B', 'field')", "addMetadata('@:native(\"x\")', 'a.B')", "keep('a')")) {
      assertEquals(List.of(), HaxeGlobalBuildMacros.targetsOf(other), other);
    }
  }

  @Test
  @DisplayName("a target covers its own package or type")
  public void testATargetCoversItsOwnPackageOrType() {
    Target recursive = new Target("a.b", true);
    assertTrue(recursive.covers("a.b.C") && recursive.covers("a.b.c.D"));
    assertFalse(recursive.covers("a.bc.D") || recursive.covers("a.C"));
    Target flat = new Target("a.b", false);
    assertTrue(flat.covers("a.b.C") && !flat.covers("a.b.c.D"));
    assertTrue(new Target("", true).covers("a.C") && new Target("a.C", false).covers("a.C"));
  }

  private List<String> problemsWith(String path, String source) {
    myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject(path, source).getVirtualFile());
    return myFixture.doHighlighting().stream()
      .map(HighlightInfo::getDescription)
      .filter(description -> description != null && description.startsWith("Unresolved symbol"))
      .toList();
  }

  private List<String> errorsIn(String source) {
    myFixture.configureByText("Main.hx", source);
    return myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
  }
}
