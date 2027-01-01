package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: repeated evaluation")
public class HaxeRepeatedEvaluationTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("the same code gets the same answer every time")
  public void testSameAnswerEveryTime() {
    String source = """
      // round %d
      class Tag { public var active:Bool; }
      class Entry {
        public final tag:Tag;
        public final level:Int;
        public function new(tag:Tag, level:Int) { this.tag = tag; this.level = level; }
      }
      class Main {
        public final entries:Array<Entry>;
        public function new(entries:Array<Entry>) { this.entries = entries; }
        public var activeEntries(get, never):Int;
        function get_activeEntries():Int { return Lambda.count(entries, x -> x.tag.active); }
        public var thirdLevelEntries(get, never):Int;
        function get_thirdLevelEntries():Int { return Lambda.count(entries, x -> x.level == 3); }
      }
      """;
    for (int round = 0; round < 40; round++) {
      assertUnknown(source.formatted(round));
    }
  }

  private void assertUnknown(String source, String... names) {
    assertEquals(List.of(), errorsIn(source), source);
    List<String> unknown = myFixture.doHighlighting().stream()
      .filter(info -> "Unresolved symbol".equals(info.getDescription()))
      .map(HighlightInfo::getText)
      .toList();
    assertEquals(List.of(names), unknown, source);
  }

  private List<String> errorsIn(String source) {
    myFixture.configureByText("Main.hx", source);
    return myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
  }
}
