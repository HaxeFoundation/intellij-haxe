package com.intellij.plugins.haxe.runner.debugger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.intellij.plugins.haxe.HaxeLightFixtureTestCase;
import com.intellij.plugins.haxe.runner.debugger.dap.ide.DapExpressionQualifier;
import com.intellij.psi.PsiElement;
import com.intellij.xdebugger.XDebuggerUtil;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.ExpressionInfo;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;

@DisplayName("Debugger: expressions")
public class HaxeDebuggerExpressionsTest extends HaxeLightFixtureTestCase {
  private static final String MAIN = """
    import display.Mode;
    import display.Sprite;
    import tools.Limits;
    class Main extends Sprite {
      var items:Array<Sprite> = [];
      function run(amount:Int) {
        var total = amount;
        stage.mode = Mode.NO_SCALE;
        stage.mode = EXACT_FIT;
        items[0].stage.mode = this.stage.mode;
        find(total).stage = null;
        for (item in items) trace('$total ${item.stage}');
        trace(Limits.MAX);
        // stage
      }
      function find(index:Int):Sprite return items[index];
    }""";

  @Override
  protected String getBasePath() {
    return "";
  }

  private void configure() {
    myFixture.addFileToProject("display/Mode.hx", """
      package display;
      enum abstract Mode(Null<Int>) {
        public var EXACT_FIT = 0;
        public var NO_BORDER;
        public var NO_SCALE = 0x2;
      }""");
    myFixture.addFileToProject("display/Align.hx", """
      package display;
      enum abstract Align(String) {
        public var TOP;
        public var LEFT = 'left';
      }""");
    myFixture.addFileToProject("display/Sprite.hx", """
      package display;
      class Sprite { public var stage:Stage; }
      class Stage {
        public static var count = 1;
        public var mode(get, set):Mode;
        public var align:Align;
      }""");
    myFixture.addFileToProject("tools/Limits.hx", """
      package tools;
      class Limits {
        static inline var BASE = 8;
        public static inline var MAX = BASE << 2;
        public static inline var NAME = "limits";
        public static var current = MAX;
      }""");
    myFixture.configureByText("Main.hx", MAIN);
  }

  private ExpressionInfo infoAt(String place, boolean sideEffectsAllowed) {
    int mark = place.indexOf('|');
    int start = MAIN.indexOf(place.replace("|", ""));
    assertTrue(start >= 0, place);
    return HaxeDebuggerExpressions.atOffset(getProject(), myFixture.getEditor().getDocument(), start + mark, sideEffectsAllowed);
  }

  private PsiElement contextElement() {
    return myFixture.getFile().findElementAt(MAIN.indexOf("find(total)"));
  }

  private XSourcePosition framePosition() {
    return XDebuggerUtil.getInstance().createPositionByElement(contextElement());
  }

  static final List<Arguments> HOVERED = List.of(
    arguments("sta|ge.mode = Mode", "stage"),
    arguments("stage.mo|de = Mode", "stage.mode"),
    arguments("stage.mode = Mode.NO_S|CALE", "Mode.NO_SCALE"),
    arguments("stage.mode = EXACT|_FIT", "0"),
    arguments("items[0].stage.mo|de", "items[0].stage.mode"),
    arguments("th|is.stage.mode", "this"),
    arguments("this.stage.mo|de", "this.stage.mode"),
    arguments("var to|tal = amount", "total"),
    arguments("run(amo|unt:Int)", "amount"),
    arguments("for (it|em in items)", "item"),
    arguments("trace('$to|tal", "total"),
    arguments("${item.sta|ge}", "item.stage"),
    arguments("var ite|ms:Array", "items"),
    arguments("Limits.MA|X", "Limits.MAX"));

  @ParameterizedTest(name = "{0}")
  @FieldSource("HOVERED")
  @DisplayName("evaluates the reference under the mouse")
  public void testEvaluatesTheReferenceUnderTheMouse(String place, String expected) {
    configure();
    ExpressionInfo info = infoAt(place, false);
    assertNotNull(info);
    String text = info.getExpressionText() != null ? info.getExpressionText() : info.getTextRange().substring(MAIN);
    assertEquals(expected, text);
  }

  static final List<String> NOT_HOVERED = List.of(
    "stage.mode = Mo|de.NO_SCALE", "import display.Mo|de", "function ru|n(", "class Ma|in", "amount:In|t", "fi|nd(total).stage",
    "find(total).sta|ge", "// sta|ge", "va|r total", "items[|0]");

  @ParameterizedTest(name = "{0}")
  @FieldSource("NOT_HOVERED")
  @DisplayName("leaves everything else alone")
  public void testLeavesEverythingElseAlone(String place) {
    configure();
    assertNull(infoAt(place, false));
  }

  @ParameterizedTest(name = "{0}")
  @FieldSource("CALLS")
  @DisplayName("evaluates calls only on request")
  public void testEvaluatesCallsOnlyOnRequest(String place, String expected) {
    configure();
    assertNull(infoAt(place, false));
    assertEquals(expected, infoAt(place, true).getTextRange().substring(MAIN));
  }

  static final List<Arguments> CALLS = List.of(
    arguments("find(total).sta|ge", "find(total).stage"));

  static final List<Arguments> REWRITTEN = List.of(
    arguments("stage.mode == Mode.NO_SCALE", "stage.mode == 0x2"),
    arguments("Mode.NO_BORDER", "1"),
    arguments("display.Align.TOP", "\"TOP\""),
    arguments("Limits.MAX + 1", "(8 << 2) + 1"),
    arguments("Limits.NAME.length", "\"limits\".length"),
    arguments("Limits.current", "tools.Limits.current"),
    arguments("Stage.count", "display.Stage.count"),
    arguments("total + stage.mode", "total + stage.mode"));

  @ParameterizedTest(name = "{0}")
  @FieldSource("REWRITTEN")
  @DisplayName("replaces what does not exist at runtime")
  public void testReplacesWhatDoesNotExistAtRuntime(String expression, String expected) {
    configure();
    assertEquals(expected, DapExpressionQualifier.qualify(getProject(), framePosition(), expression));
  }

  static final List<Arguments> NAMED = List.of(
    arguments("stage.mode", "2", "NO_SCALE"),
    arguments("this.stage.mode", "1", "NO_BORDER"),
    arguments("Mode.EXACT_FIT", "0", "EXACT_FIT"),
    arguments("stage.align", "\"left\"", "LEFT"),
    arguments("stage.align", "\"TOP\"", "TOP"),
    arguments("stage.mode", "7", null),
    arguments("total", "2", null));

  @ParameterizedTest(name = "{0} = {1}")
  @FieldSource("NAMED")
  @DisplayName("names the value of an enum abstract")
  public void testNamesTheValueOfAnEnumAbstract(String expression, String value, String expected) {
    configure();
    assertEquals(expected, HaxeDebuggerExpressions.constantName(getProject(), contextElement(), expression, value));
  }
}
