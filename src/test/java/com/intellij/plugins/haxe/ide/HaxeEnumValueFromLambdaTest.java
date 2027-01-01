package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: enum values returned by a lambda")
public class HaxeEnumValueFromLambdaTest extends HaxeToolkitLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
  }

  @Test
  @DisplayName("an enum value returned by a lambda whose return type is known")
  public void testEnumValueReturnedByALambda() {
    myFixture.addFileToProject("paint/Shade.hx", "package paint; enum Shade { Dark; Light; }");
    myFixture.addFileToProject("paint/Tone.hx", "package paint; enum abstract Tone(Int) { var Warm = 1; var Cold = 2; }");
    String lambda = """
      class Main {
        static function shade(pick:Int->paint.Shade):Void {}
        static function tone(pick:Int->paint.Tone):Void {}
        static function f(shades:Map<Int, paint.Shade>):Int { %s return 1; }
      }
      """;
    assertAccepted(
      lambda.formatted("shade(i -> Dark);"),
      lambda.formatted("shade(i -> i > 1 ? Dark : Light);"),
      lambda.formatted("shade(i -> shades != null && shades.exists(i) ? shades.get(i) : Light);"),
      lambda.formatted("shade(i -> { return Dark; });"),
      lambda.formatted("shade(function(i) { return Dark; });"),
      lambda.formatted("shade(function(i) return Dark);"),
      lambda.formatted("tone(i -> Warm);"),
      lambda.formatted("tone(i -> { if (i > 1) return Cold; return Warm; });"));
    assertEquals(List.of("Unresolved symbol"), hintsIn(lambda.formatted("shade(i -> Warm);"), "Unresolved symbol"));
  }

  private List<String> hintsIn(String source, String start) {
    myFixture.configureByText("Main.hx", source);
    return myFixture.doHighlighting().stream()
      .map(HighlightInfo::getDescription)
      .filter(description -> description != null && description.startsWith(start))
      .toList();
  }

  private void assertAccepted(String... sources) {
    StringBuilder rejected = new StringBuilder();
    for (String source : sources) {
      List<String> errors = errorsIn(source);
      for (HighlightInfo info : myFixture.doHighlighting()) {
        if ("Unresolved symbol".equals(info.getDescription())) errors.add(info.getDescription() + ": " + info.getText());
      }
      if (errors.isEmpty()) continue;
      rejected.append(source).append("  => ").append(errors).append("\n\n");
    }
    assertEquals("", rejected.toString());
  }

  private List<String> errorsIn(String source) {
    myFixture.configureByText("Main.hx", source);
    List<String> errors = new ArrayList<>();
    for (HighlightInfo info : myFixture.doHighlighting(HighlightSeverity.ERROR)) {
      errors.add(info.getDescription());
    }
    return errors;
  }
}
