package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: Dynamic arguments")
public class HaxeDynamicArgumentTest extends HaxeToolkitLightFixtureTestCase {

  private static final String FUTURE = """
    class Future<T> {
      public function new() {}
      public static function withValue<T>(value:T):Future<T> return new Future<T>();
    }
    """;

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
  @DisplayName("a Dynamic argument leaves the choice to the expected type")
  public void testDynamicArgumentAndExpectedType() {
    assertEquals(List.of(), errorsIn(FUTURE + """
      class Main {
        static function use(future:Future<String>) {}
        static function returned(type:Class<Dynamic>):Future<String> return Future.withValue(Type.createInstance(type, []));
        static function assigned(value:Dynamic) {
          var future:Future<String> = Future.withValue(value);
          future = Future.withValue(value);
          use(Future.withValue(value));
        }
      }
      """));
    assertEquals(List.of("Incompatible type: Future<Dynamic> should be Future<String>"), errorsIn(FUTURE + """
      class Main {
        static function returned(future:Future<Dynamic>):Future<String> {
          return future;
        }
      }
      """));
    assertEquals(List.of("Incompatible type: Future<Int> should be Future<String>"), errorsIn(FUTURE + """
      class Main {
        static function returned(value:Int):Future<String> {
          return Future.withValue(value);
        }
      }
      """));
  }

  private List<String> errorsIn(String source) {
    myFixture.configureByText("Main.hx", source);
    return myFixture.doHighlighting(HighlightSeverity.ERROR).stream().map(HighlightInfo::getDescription).toList();
  }
}
