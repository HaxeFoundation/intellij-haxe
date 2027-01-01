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

@DisplayName("Annotation: imports for macro code")
public class HaxeMacroContextImportTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("types imported under #if macro in a macro function's signature")
  public void testMacroGuardedImport() {
    assertAccepted(
      macroFunction("#if macro\nimport haxe.macro.Expr;\n#end", "return body;"),
      macroFunction("#if (macro || display)\nimport haxe.macro.Expr;\n#end", "return body;"),
      macroFunction("#if macro\nimport haxe.macro.Expr;\n#end", "return macro 1;"),
      macroFunction("import haxe.macro.Expr;", "return body;"));
    myFixture.addFileToProject("Picker.hx", """
      #if macro
      import haxe.macro.Expr;
      #end

      class Picker {
        public static macro function pick(a:Expr, b:Expr):Expr {
          return macro $a && $b;
        }
      }
      """);
    assertAccepted(
      inFunction("Bool", "flag:Bool", "return flag && Picker.pick(true, false);"),
      inFunction("Bool", "", "return Picker.pick(true, false);"),
      inFunction("Bool", "flag:Bool", "return flag && (Picker.pick(true, false) : Bool);"),
      inFunction("Bool", "", "var v:Bool = Picker.pick(true, false); return v;"),
      inFunction("Bool", "", "return !Picker.pick(true, false);"));
  }

  private static String inFunction(String returnType, String parameters, String body) {
    return "class Main {\n  static function f(" + parameters + "):" + returnType + " {\n    " + body + "\n  }\n}\n";
  }

  private static String macroFunction(String imports, String body) {
    return imports + "\n\nclass Main {\n  public static macro function pick(body:Expr):Expr {\n    " + body + "\n  }\n}\n";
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
