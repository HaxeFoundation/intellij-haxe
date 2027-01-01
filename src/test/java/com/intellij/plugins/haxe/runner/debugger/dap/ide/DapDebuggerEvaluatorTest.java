package com.intellij.plugins.haxe.runner.debugger.dap.ide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.intellij.openapi.editor.Document;
import com.intellij.plugins.haxe.HaxeLightFixtureTestCase;
import com.intellij.plugins.haxe.runner.debugger.hxcpp.intellij.HxcppIntellijBackend;
import com.intellij.testFramework.PlatformTestUtil;
import com.intellij.xdebugger.XDebuggerUtil;
import com.intellij.xdebugger.XSourcePosition;
import com.intellij.xdebugger.evaluation.ExpressionInfo;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Debugger: evaluator")
public class DapDebuggerEvaluatorTest extends HaxeLightFixtureTestCase {
  private static final String MAIN = """
    import geom.Point;
    class Main {
      static function main() {
        var point = new Point();
        trace(point.x);
      }
    }""";

  @Override
  protected String getBasePath() {
    return "";
  }

  private void configure() {
    myFixture.addFileToProject("geom/Point.hx", """
      package geom;
      class Point { public static var ORIGIN = new Point(); public var x = 1; public function new() {} }""");
    myFixture.configureByText("Main.hx", MAIN);
  }

  @Test
  @DisplayName("offers the expression under the mouse")
  public void testOffersTheExpressionUnderTheMouse() {
    configure();
    Document document = myFixture.getEditor().getDocument();
    DapDebuggerEvaluator evaluator = new DapDebuggerEvaluator(null, 0, null);
    ExpressionInfo info = PlatformTestUtil.waitForPromise(
      evaluator.getExpressionInfoAtOffsetAsync(getProject(), document, MAIN.indexOf("x);"), false));
    assertNotNull(info);
    assertEquals("point.x", info.getTextRange().substring(MAIN));
  }

  @Test
  @DisplayName("hxcpp sessions resolve class names through the imports")
  public void testHxcppSessionsResolveClassNamesThroughTheImports() throws Exception {
    configure();
    XSourcePosition position = XDebuggerUtil.getInstance().createPositionByElement(
      myFixture.getFile().findElementAt(MAIN.indexOf("trace")));
    try (HxcppIntellijBackend backend = new HxcppIntellijBackend(1, List.of())) {
      assertEquals("geom.Point.ORIGIN.x", backend.qualifyExpression(getProject(), position, "Point.ORIGIN.x"));
    }
  }
}
