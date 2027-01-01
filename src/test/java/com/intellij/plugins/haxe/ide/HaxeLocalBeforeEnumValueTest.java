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

@DisplayName("Annotation: local variables named like an enum value")
public class HaxeLocalBeforeEnumValueTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("a local variable named like a value of the expected enum")
  public void testLocalVariableWinsOverAnExpectedEnumValue() {
    String source = """
      enum Side {
        Left;
        Right;
      }

      class Main {
        static function take(side:Side):Void {}

        static function test(Left:%s):Void {
          take(Left);
        }
      }
      """;
    assertAccepted(source.formatted("Side"));
    assertErrors(source.formatted("Int"), "Type mismatch (Expected: 'Side' got: 'Int')");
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

  private void assertErrors(String source, String... expected) {
    assertEquals(List.of(expected), errorsIn(source), source);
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
