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
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Annotation: type parameters from the expected type")
public class HaxeExpectedTypeInferenceTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("a constrained type parameter inferred from the expected type")
  public void testConstrainedTypeParameterFromExpectedType() {
    assertAccepted(
      constrained("use(find(\"a\"));"),
      constrained("o.method(find(\"a\"));"),
      constrained("leaves.push(find(\"a\"));"),
      constrained("fn(find(\"a\"));"),
      constrained("var l:Leaf = same(find(\"a\"));"),
      constrained("var a:Array<Leaf> = [find(\"a\")];"),
      constrained("use((find(\"a\") : Leaf));"),
      constrained("var l = (find(\"a\") : Leaf); use(l);"),
      constrained("use(any(\"a\"));"),
      constrained("(any(\"1\") : String).length;"),
      constrained("var l:Leaf = find(\"a\");"),
      constrained("new Holder(find(\"a\"));"),
      constrained("takesBase(find(\"a\"));"),
      constrained("use(same(new Leaf()));"),
      constrained("var l:Leaf = true ? find(\"a\") : null;"),
      constrained("use(cast find(\"a\"));"));
    assertErrors(constrained("takesString(find(\"a\"));"), "Type mismatch (Expected: 'String' got: 'Base')");
    assertErrors(constrained("var n:Array<Int> = [find(\"a\")];"), "Incompatible type: Array<T:Base> should be Array<Int>");
    assertErrors(constrained("(find(\"a\") : String);"), "Statement of type 'T:Base' does not unify with asserted type 'String.'");
    assertErrorsIncluding(constrained("function g<G:Base>(v:G) { use(v); }"), "Type mismatch (Expected: 'Leaf' got: 'Base')");
    assertErrorsIncluding(constrained("function g<G:Base>(v:G) { use(same(v)); }"), "Type mismatch (Expected: 'Leaf' got: 'Base')");
  }

  private static String constrained(String statement) {
    return """
      class Base {
        public function new() {}
      }

      class Leaf extends Base {
        public var tag = "leaf";
      }

      class Holder {
        public function new(leaf:Leaf) {}
        public function method(leaf:Leaf):String return leaf.tag;
      }

      class Main {
        static function find<T:Base>(name:String):T {
          return cast new Leaf();
        }

        static function any<T>(name:String):T {
          return cast name;
        }

        static function same<T:Base>(v:T):T {
          return v;
        }

        static function use(leaf:Leaf):String {
          return leaf.tag;
        }

        static function takesBase(base:Base):Void {}

        static function takesString(text:String):Void {}

        static function test(o:Holder, leaves:Array<Leaf>, fn:Leaf->String):Void {
          %s
        }
      }
      """.formatted(statement);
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

  private void assertErrorsIncluding(String source, String expected) {
    List<String> errors = errorsIn(source);
    assertTrue(errors.contains(expected), source + " => " + errors);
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
