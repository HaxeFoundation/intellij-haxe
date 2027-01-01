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

@DisplayName("Annotation: receivers of an enum match")
public class HaxeEnumMatchReceiverTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("EnumValue.match on a call receiver, without importing the enum's constructors")
  public void testEnumMatchOnCallReceiver() {
    addOptionToStd();
    assertAccepted(
      enumMatch("Type.typeof(v).match(TFunction)"),
      enumMatch("Type.typeof(v).match(TClass(_))"),
      enumMatch("Type.typeof(v).match(TClass(String))"),
      enumMatch("vt(v).match(TFunction)"),
      enumMatch("(Type.typeof(v) : Type.ValueType).match(TFunction)"),
      enumMatch("opt(v).match(None)"),
      enumMatch("Type.typeof(v).match(_)"),
      enumMatch("k.match(_)"),
      enumMatch("(Type.typeof(v)).match(TFunction)"),
      enumMatch("Type.typeof(v).match(TFunction | TObject)"),
      enumMatch("Type.typeof(v).match(Type.ValueType.TFunction)"),
      enumMatch("get(v).match(KA)"),
      enumMatch("o.match(None)"),
      enumMatch("switch Type.typeof(v) { case TFunction: true; case _: false; }"),
      "import Type.ValueType;\n" + enumMatch("Type.typeof(v).match(TFunction)"));
    assertErrors(enumMatch("Type.typeof(v).match(Nope)"), "Unrecognized pattern");
    assertErrors(enumMatch("k.match(Nope)"), "Unrecognized pattern");
  }

  private void addOptionToStd() {
    myFixture.addFileToProject("haxe/ds/Option.hx", "package haxe.ds;\nenum Option<T> { Some(v:T); None; }");
  }

  private static String enumMatch(String expression) {
    return """
      enum Kind {
        KA;
        KB(v:Int);
      }

      class Main {
        static function vt(v:Dynamic):Type.ValueType return Type.typeof(v);

        static function opt(v:Dynamic):haxe.ds.Option<Int> return Some(1);

        static function get(v:Dynamic):Kind return KA;

        static function test(v:Dynamic, k:Kind, o:haxe.ds.Option<Int>):Bool {
          return %s;
        }
      }
      """.formatted(expression);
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
