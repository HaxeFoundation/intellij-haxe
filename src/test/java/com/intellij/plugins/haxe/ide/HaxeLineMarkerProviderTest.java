package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.GutterMark;
import com.intellij.icons.AllIcons;
import com.intellij.plugins.haxe.HaxeLightFixtureTestCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Line markers")
public class HaxeLineMarkerProviderTest extends HaxeLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Test
  @DisplayName("recursive calls are marked, but not in inactive code")
  public void testRecursiveCalls() {
    assertEquals(1, recursionMarkers("countdown(n - 1);"));
    assertEquals(0, recursionMarkers("#if some_define_nobody_sets countdown(n - 1); #end"));
  }

  private int recursionMarkers(String call) {
    myFixture.configureByText("Main.hx", "class Main { static function countdown(n:Int):Void { if (n > 0) { " + call + " } } }");
    List<GutterMark> gutters = myFixture.findAllGutters();
    return (int)gutters.stream().filter(mark -> AllIcons.Gutter.RecursiveMethod.equals(mark.getIcon())).count();
  }
}
