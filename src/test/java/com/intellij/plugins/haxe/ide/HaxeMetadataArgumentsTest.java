package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: names in metadata")
public class HaxeMetadataArgumentsTest extends HaxeToolkitLightFixtureTestCase {

  private static final String UNRESOLVED = "Unresolved symbol";

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
  }

  @Test
  @DisplayName("a macro class declared for macros alone is found by its module")
  public void testMacroClassUnderIfMacro() {
    myFixture.addFileToProject("tools/Wire.hx", "package tools;\n#if macro\nclass Wire { public static function build() return null; }\n#end\n");
    assertMarked("@:build(tools.Wire.build()) class Main {}");
    assertMarked("@:build(tools.Gone.build()) class Main {}", "Gone", "build");
    assertMarked("@:access(tools.Wire) class Main {}", "Wire");
  }

  @Test
  @DisplayName("a build macro that its class does not declare is reported")
  public void testMisspelledBuildMacro() {
    myFixture.addFileToProject("tools/Open.hx", "package tools;\nclass Open { public static macro function build():Dynamic return null; }\n");
    myFixture.addFileToProject("tools/Half.hx", "package tools;\nclass Half {\n#if macro\npublic static function build() return null;\n#end\n}\n");
    assertMarked("@:build(tools.Open.build()) @:build(tools.Half.build()) class Main {}");
    assertMarked("@:build(tools.Open.biuld()) @:build(tools.Half.biuld()) class Main {}", "biuld", "biuld");
  }

  @Test
  @DisplayName("only metadata that names declarations has its arguments looked up")
  public void testMetadataArguments() {
    assertMarked("@:dox(hide) @:meta(name) @:custom(foo.bar, baz) class Main {}");
    assertMarked("@:access(missing.Other) class Main {}", "missing", "Other");
    assertMarked("@:build(Missing.build()) class Main {}", "Missing", "build");
  }

  private void assertMarked(String source, String... names) {
    assertMarkedAs(UNRESOLVED, source, names);
  }

  private void assertMarkedAs(String message, String source, String... names) {
    myFixture.configureByText("Main.hx", source);
    List<String> expected = new ArrayList<>();
    for (String name : names) expected.add(name + ": " + message);
    List<String> marked = new ArrayList<>();
    for (HighlightInfo info : myFixture.doHighlighting()) {
      String description = info.getDescription();
      if (description != null && description.startsWith(UNRESOLVED)) marked.add(info.getText() + ": " + description);
    }
    assertEquals(expected, marked, source);
  }
}
