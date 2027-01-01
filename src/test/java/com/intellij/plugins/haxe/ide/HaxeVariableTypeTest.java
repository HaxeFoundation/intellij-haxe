package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: types of variables")
public class HaxeVariableTypeTest extends HaxeToolkitLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
    myFixture.addFileToProject("Dict.hx", """
      class Dict<V> {
        public function new() {}
        public function get(key:String):Null<V> return null;
        public function set(key:String, value:V):Void {}
        public function pairs():Array<{key:String, value:V}> return [];
      }
      """);
  }

  @Test
  @DisplayName("a variable's type is its own, whatever its reader expects")
  public void testReaderDoesNotDecideTheTypeOfAVariable() {
    for (String read : List.of("t.kept = t.own;", "kept = own;", "var local = [A => 'a']; kept = local;")) {
      myFixture.configureByText("Main.hx", """
        enum Letter { A; B; }
        class Main {
          var own = [A => 'a', B => 'b'];
          var kept:Map<EnumValue, String>;
          function f(t:Main) { %s }
        }
        """.formatted(read));
      List<String> errors = myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
      assertEquals(List.of("Incompatible type: haxe.ds.Map<Letter, String> should be Map<EnumValue, String>"), errors, read);
    }
  }
}
