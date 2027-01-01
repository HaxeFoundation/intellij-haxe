package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: members of values without a known type")
public class HaxeUncheckedMembersTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("members of a Dynamic value are not reported")
  public void testMembersOfDynamic() {
    assertMarked(inFunction("d:Dynamic", "trace(d.a); trace(d.a.b.c); d.set = 1; d.call(1).then.more();"));
    assertMarked(inFunction("list:Array<Dynamic>", "trace(list[0].name); for (entry in list) trace(entry.name);"));
    assertMarked(inFunction("d:Null<Dynamic>", "trace(d.a);"));
    assertMarked("typedef Json = Dynamic;\n" + inFunction("d:Json", "trace(d.a);"));
    assertMarked(inFunction("", "try { trace(1); } catch (e:Dynamic) { trace(e.message); }"));
  }

  @Test
  @DisplayName("members of a value without a known type are not reported")
  public void testMembersOfAnUntypedParameter() {
    assertMarked(inFunction("row", "trace(row.name);"));
    assertMarked(inFunction("", "var matches = function(row) return row.name == 'a'; trace(matches);"));
  }

  @Test
  @DisplayName("a value of a constrained type parameter has the members of the constraint and no others")
  public void testMembersOfAConstrainedTypeParameter() {
    assertMarked("""
      class Foo { public function known():Void {} }
      class Main {
        static function make<T:Foo>(n:Int):T return null;
        static function f() {
          make(1).known();
          make(1).missing();
          var kept = make(1);
          kept.known();
          kept.absent();
        }
      }
      """, "missing", "absent");
  }

  @Test
  @DisplayName("a constraint that is a type parameter does not settle the members")
  public void testMembersBehindAnOpenConstraint() {
    myFixture.addFileToProject("Group.hx", """
      class Foo { public function known():Void {} }
      class Group<B> { public function new() {} public function get<T:B>(n:Int):T return null; }
      """);
    myFixture.addFileToProject("Make.hx", """
      class Make {
        public static function same<K, T:K>(k:K):T return null;
        public static function nested<B:Group.Foo, T:B>(n:Int):T return null;
      }
      """);
    assertMarked(inFunction("", "var g = new Group<Group.Foo>(); g.get(1).known();"));
    assertMarked(inFunction("", "Make.same('a').length; var kept = Make.same('a'); kept.length;"));
    assertMarked(inFunction("", "Make.nested(1).known(); Make.nested(1).missing();"), "missing");
  }

  @Test
  @DisplayName("names in untyped code are not reported")
  public void testUntypedCode() {
    assertMarked(inFunction("s:String", "trace(untyped s.nothing);"));
    assertMarked(inFunction("s:String", "untyped { trace(s.nothing); s.more(); }"));
    assertMarked(inFunction("s:String", "trace(untyped __global__.a);"));
    assertMarked("class Main { static function f(s:String) untyped { return s.nothing; } }");
  }

  @Test
  @DisplayName("a member the receiver's type lacks is reported")
  public void testMembersOfAKnownType() {
    assertMarked(inFunction("s:String", "trace(s.nothing);"), "nothing");
    assertMarked(inFunction("s:String", "trace(s.length.nothing);"), "nothing");
    assertMarked(inFunction("s:String", "trace(untyped s.first, s.second);"), "second");
    assertMarked(inFunction("d:Dynamic, s:String", "trace(d.a, s.nothing);"), "nothing");
    assertMarked("class Other {}\n" + inFunction("", "trace(Other.nothing);"), "nothing");
    assertMarked(inFunction("", "trace(missing);"), "missing");
    assertMarked(inFunction("", "trace(missing.member);"), "missing", "member");
    assertMarked(inFunction("", "missing().member();"), "missing", "member");
    assertMarked(inFunction("", "trace(haxe.Nothing);"), "Nothing");
    assertMarked(inFunction("x:haxe.Nothing", "trace(1);"), "Nothing");
  }

  @Test
  @DisplayName("an abstract that answers dot access with a function has any member")
  public void testAbstractWithDotAccess() {
    String node = "abstract Node(String) { @:op(a.b) function child(name:String):Node return this; public function text():String return this; }\n";
    assertMarked(node + inFunction("n:Node", "trace(n.a.b.text());"));
    assertMarked("abstract Node(String) { @:op(a + b) function plus(o:Node):Node return this; }\n" + inFunction("n:Node", "trace(n.a);"), "a");
  }

  @Test
  @DisplayName("an argument of an unknown function may be a value of the enum it takes")
  public void testArgumentOfAnUnknownFunction() {
    assertMarked(inFunction("", "missing(1, Left);"), "missing");
    assertMarked(inFunction("", "missing(left);"), "missing", "left");
    assertMarked(inFunction("n:Int", "f(Left);"), "Left");
    assertMarked(inFunction("d:Dynamic", "d.register(Missing);"), "Missing");
    assertMarked(inFunction("row", "row.call(Missing);"), "Missing");
  }

  @Test
  @DisplayName("an abstract that forwards everything to a Dynamic has any member")
  public void testAbstractOverDynamic() {
    assertMarked("@:forward abstract Open(Dynamic) {}\n" + inFunction("o:Open", "trace(o.a.b); o.c = 1;"));
    assertMarked("typedef Any2 = Dynamic;\n@:forward abstract Open(Any2) {}\n" + inFunction("o:Open", "trace(o.a);"));
    assertMarked("abstract Closed(Dynamic) {}\n" + inFunction("o:Closed", "trace(o.a);"), "a");
    assertMarked("@:forward abstract Text(String) {}\n" + inFunction("o:Text", "trace(o.length, o.a);"), "a");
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
