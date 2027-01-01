package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: type parameters bound through structures")
public class HaxeStructureBindingTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("an argument types the parameter of a lambda through Iterable and other structures")
  public void testLambdaParameterTypedThroughAStructure() {
    String rows = "rows:Array<{name:String}>";
    assertMarked(inFunction(rows, "Lambda.find(rows, x -> x.name == '').name;"));
    assertMarked(inFunction(rows, "Lambda.exists(rows, x -> x.nope == '');"), "nope");
    assertMarked(inFunction(rows, "Lambda.count(rows, function(x) return x.nope == '');"), "nope");
    assertMarked(inFunction("rows:Map<String, {name:String}>", "Lambda.find(rows, x -> x.name == '' || x.nope);"), "nope");
    assertMarked(inFunction("rows:List<{name:String}>", "Lambda.find(rows, x -> x.name == '' || x.nope);"), "nope");

    String take = "class Take { public static function box<T>(it:Box<T>, f:T->Dynamic):Void {} public static function node<T>(it:Node<T>, f:T->Dynamic):Void {} }\n"
                  + "typedef Box<T> = {value:T};\ntypedef Node<T> = {value:T, next:Node<T>};\n";
    assertMarked(take + inFunction("b:{value:String}", "Take.box(b, x -> x.length); Take.box(b, x -> x.nope);"), "nope");
    assertMarked(take + inFunction("", "Take.box({value: 'a'}, x -> x.length); Take.box({value: 1}, x -> x.nope);"), "nope");
    assertMarked(take + inFunction("c:{value:String, next:Node<String>}", "Take.node(c, x -> x.length); Take.node(c, x -> x.nope);"), "nope");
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
