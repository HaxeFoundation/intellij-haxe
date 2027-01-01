package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: enum values where their type is expected")
public class HaxeExpectedEnumValueTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("an enum value needs no import wherever the compiler passes the expected type")
  public void testEnumValueWhereItsTypeIsExpected() {
    myFixture.addFileToProject("paint/Shade.hx", "package paint; enum Shade { Dark; Light; Tinted(by:Int); }");
    myFixture.addFileToProject("paint/Tone.hx", "package paint; enum abstract Tone(Int) { var Low = 1; static public function parse():Tone return Low; }");
    String text = """
      using Main.Ext;
      class Ext { public static function tint(n:Int, pick:Int->paint.Shade):Void {} }
      typedef Shades = Iterable<paint.Shade>;
      typedef Listener = paint.Shade->Void;
      abstract Wrapped(paint.Shade) from paint.Shade {}
      abstract Either(Dynamic) from paint.Shade from Int {}
      class Main {
        static function shade(pick:Int->paint.Shade):Void {}
        static function named(shades:Dynamic<paint.Shade>):Void {}
        static function f(c:Bool, n:Int, v:paint.Shade, ?told:paint.Shade->Void, ?heard:Listener):Void { %s }
      }
      """;
    assertAccepted(Stream.of(
      "var f:Int->paint.Shade = i -> Dark;",
      "var f:Int->paint.Shade = null; f = i -> Light;",
      "var a:Array<paint.Shade> = [for (i in 0...3) Dark];",
      "var a:Array<paint.Shade> = [for (i in 0...3) if (i > 1) Dark else Light];",
      "var a:Array<paint.Shade> = [while (n-- > 0) Dark];",
      "var a:Array<paint.Shade> = [for (i in 0...3) { trace(i); Dark; }];",
      "var a:Array<paint.Shade> = [c ? Dark : Light];",
      "var a:Array<Array<paint.Shade>> = [[Dark]];",
      "var a:Iterable<paint.Shade> = [Dark, Light];",
      "var a:Map<String, Array<paint.Shade>> = ['a' => [Dark]];",
      "var a:{s:Array<paint.Shade>} = {s: [Dark]};",
      "shade(i -> { Dark; });",
      "shade(i -> if (i > 1) Dark else Light);",
      "shade(i -> switch (i) { case 1: Dark; default: { Light; } });",
      "n.tint(i -> Dark);",
      "var g = shade; g(i -> Dark);",
      "trace((Dark : paint.Shade));",
      "v = c ? Dark : throw 'x';",
      "v = try Dark catch (e:Dynamic) Light;",
      "v = { trace(1); Dark; };",
      "told(Dark); heard(Light);",
      "var a:Shades = [Dark]; var b:Null<Iterable<paint.Shade>> = [Light];",
      "var a:Array<paint.Shade> = []; a[0] = Dark;",
      "var a:Wrapped = Dark;",
      "named({a: Dark});",
      "var g = function() { if (n == 0) return null; if (c) return paint.Shade.Light; return Dark; };",
      "var a:paint.Tone = Low;",
      "v = Tinted(1);").map(text::formatted).toArray(String[]::new));
    for (String rejected : List.of("shade(function(i) { Dark; });", "for (i in 0...3) Dark;", "shade(i -> { Dark; Light; });", "trace(cast(Dark, paint.Shade));",
                                   "var a:Map<Int, paint.Shade> = new Map(); a[1] = Dark;", "var a:Either = Dark;",
                                   "var g = function() { if (c) return Dark; return paint.Shade.Light; };",
                                   "var g = function() { if (c) return null; return Dark; };")) {
      assertEquals(List.of("Unresolved symbol"), hintsIn(text.formatted(rejected), "Unresolved symbol"), rejected);
    }
    assertEquals(List.of("Unresolved type"), hintsIn(text.formatted("var a:paint.Tone = parse();"), "Unresolved"));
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
