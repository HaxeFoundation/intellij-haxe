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

@DisplayName("Annotation: enum values in a case")
public class HaxeEnumValueInCaseTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("an enum value next to null in a case")
  public void testEnumValueNextToNullInACase() {
    myFixture.addFileToProject("paint/Shade.hx", "package paint; enum Shade { Dark; Light; Tinted(by:Int); }");
    String match = "class Main { static function f(v:Null<paint.Shade>):Int { return switch v { %s } } }";
    assertAccepted(
      match.formatted("case Tinted(i): i; case null | Dark: 1; case Light: 2;"),
      match.formatted("case Tinted(i): i; case Dark | null: 1; case Light: 2;"),
      match.formatted("case null | Dark | Light: 1; case Tinted(i): i;"),
      match.formatted("case Dark: 1; case Light: 2; case _: 3;"),
      match.formatted("case null: 1; case Dark: 2; case _: 3;"));
    assertEquals(List.of("Unresolved symbol"), hintsIn(match.formatted("case null | Nope: 1; case _: 2;"), "Unresolved symbol"));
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
