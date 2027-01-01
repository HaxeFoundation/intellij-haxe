package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: enum values in a comparison")
public class HaxeComparedEnumValueTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("a comparison finds the values of the left side's enum")
  public void testEnumValueInAComparison() {
    String shades = "class Shades { public static function of(v:Int):paint.Shade return null; }\n";
    myFixture.addFileToProject("paint/Shade.hx", "package paint; enum Shade { Dark; Light; }");
    assertMarked(shades + inFunction("v:Int", "trace(Shades.of(v) == Dark);"));
    assertMarked(shades + inFunction("v:Int", "trace(Shades.of(v) != Dark);"));
    assertMarked(shades + inFunction("shade:paint.Shade", "trace(shade == Dark);"));
    assertMarked(shades + inFunction("", "var shade = Shades.of(1); trace(shade == Dark);"));
    assertMarked(shades + inFunction("v:Int", "trace(Shades.of(v) == Green);"), "Green");
  }

  private static String inFunction(String parameters, String body) {
    return "class Main {\n  static function f(" + parameters + ") {\n    " + body + "\n  }\n}\n";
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
