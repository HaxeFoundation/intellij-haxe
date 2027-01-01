package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: members a build macro may have added")
public class HaxeGeneratedMembersTest extends HaxeToolkitLightFixtureTestCase {

  private static final String UNRESOLVED = "Unresolved symbol";

  private static final String MAY_BE_GENERATED = "Unresolved symbol (compile-time macros used)";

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
  @DisplayName("a member a build macro may have added is a weak warning")
  public void testMemberOfAMacroBuiltClass() {
    String classes = """
      class Tools { public static function build() { return null; } }
      @:build(Tools.build()) class Built { public function new() {} }
      class Derived extends Built {}
      class Plain { public function new() {} }
      """;
    assertMarkedAs(MAY_BE_GENERATED, classes + inFunction("b:Built", "trace(b.added);"), "added");
    assertMarkedAs(MAY_BE_GENERATED, classes + inFunction("b:Derived", "trace(b.added);"), "added");
    assertMarkedAs(MAY_BE_GENERATED, classes + inFunction("", "trace(Built.added);"), "added");
    assertMarkedAs(MAY_BE_GENERATED, classes + inFunction("b:Built", "trace(b.added().more, b.added.more);"), "added", "added");
    assertMarked(classes + inFunction("b:Plain", "trace(b.added);"), "added");
    assertMarkedAs(MAY_BE_GENERATED, classes + "@:build(Tools.build()) " + inFunction("", "trace(added); added();"), "added", "added");
    assertMarked(classes + inFunction("", "trace(added);"), "added");
  }

  @Test
  @DisplayName("a generated member is recognized on an array element, a call and a value in parentheses")
  public void testMemberOfAMacroBuiltClassOnOtherReceivers() {
    myFixture.addFileToProject("Built.hx", "@:build(Gen.run()) class Built { public function new() {} public static function make():Built return new Built(); }");
    myFixture.addFileToProject("Gen.hx", "class Gen { public static macro function run():Dynamic return null; }");
    for (String receiver : List.of("all[0]", "[for (i in 0...3) Built.make()][0]", "Built.make()", "(one)", "maybe")) {
      assertMarkedAs(MAY_BE_GENERATED, inFunction("all:Array<Built>, one:Built, maybe:Null<Built>", receiver + ".generated();"), "generated");
    }
    assertMarked(inFunction("all:Array<Array<Int>>", "all[0].generated();"), "generated");
  }

  @Test
  @DisplayName("a type parameter constrained to a macro-built class")
  public void testTypeParameterConstrainedToAMacroBuiltClass() {
    myFixture.addFileToProject("Built.hx", "@:build(Gen.run()) class Built { public function new() {} }");
    myFixture.addFileToProject("Gen.hx", "class Gen { public static macro function run():Dynamic return null; }");
    myFixture.addFileToProject("Make.hx", "class Make { public static function built<T:Built>(n:Int):T return null; }");
    assertMarkedAs(MAY_BE_GENERATED, inFunction("", "Make.built(1).generated(); var kept = Make.built(1); kept.added();"), "generated", "added");
  }

  @Test
  @DisplayName("the macros of a test framework add nothing a test could name")
  public void testNamesInATestClass() {
    myFixture.addFileToProject("utest/ITest.hx", "package utest; @:autoBuild(utest.TestBuilder.build()) interface ITest {}");
    myFixture.addFileToProject("utest/Test.hx", "package utest; class Test implements ITest { public function new() {} }");
    assertMarked("class Main extends utest.Test { function testAdded() { trace(added); } }", "added");
  }

  @Test
  @DisplayName("a member declared Dynamic in a macro-built class may take an enum's values")
  public void testArgumentOfAMemberTypedByAMacro() {
    myFixture.addFileToProject("Signal.hx", "@:genericBuild(SignalMacro.build()) class Signal<T> { public var dispatch:Dynamic; public function add(n:Int):Void {} }");
    myFixture.addFileToProject("Open.hx", "class Open { public var dispatch:Dynamic; }");
    assertMarked(inFunction("s:Signal<Int->Void>", "s.dispatch(1, Left);"));
    assertMarked(inFunction("s:Signal<Int->Void>", "s.dispatch(1, left); s.add(Left);"), "left", "Left");
    assertMarked(inFunction("s:Open", "s.dispatch(1, Left);"), "Left");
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
