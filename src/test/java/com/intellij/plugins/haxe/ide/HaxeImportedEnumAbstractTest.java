package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: values of an imported enum abstract")
public class HaxeImportedEnumAbstractTest extends HaxeToolkitLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
    myFixture.addFileToProject("Shelf.hx", """
      class Shelf {}
      enum abstract ShelfEnd(String) {
        var Left;
        var Right;
        public static function opposite(end:ShelfEnd):ShelfEnd return end == Left ? Right : Left;
      }
      """);
  }

  @Test
  @DisplayName("enum values imported through both their module and their type")
  public void testEnumValuesImportedTwice() {
    assertUnknown("""
                    import Shelf;
                    import Shelf.ShelfEnd;
                    class Main {
                      static function place(end:ShelfEnd) {}
                      static function main() {
                        for (book in [{end: Left, id: 'a'}, {end: Right, id: 'b'}]) { place(book.end); book.nope; }
                      }
                    }
                    """, "nope");
  }

  @Test
  @DisplayName("an import of everything in an enum abstract")
  public void testEverythingInAnEnumAbstract() {
    assertUnknown("""
                    import Shelf.ShelfEnd.*;
                    class Main {
                      static function main() {
                        var end = Left;
                        trace(end, opposite(Right), Middle);
                      }
                    }
                    """, "Middle");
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
