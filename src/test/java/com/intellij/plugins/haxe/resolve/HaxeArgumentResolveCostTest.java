package com.intellij.plugins.haxe.resolve;

import com.intellij.plugins.haxe.HaxeLightFixtureTestCase;
import com.intellij.plugins.haxe.lang.psi.HaxeResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Resolve: cost of call arguments")
public class HaxeArgumentResolveCostTest extends HaxeLightFixtureTestCase {
  private static final int ARGUMENTS = 16;

  @Override
  protected String getBasePath() {
    return "";
  }

  @Test
  @DisplayName("arguments reading fields of one parameter")
  public void testArgumentsReadingFieldsOfOneParameter() {
    String source = """
      typedef Data = {%s}
      class Main {
        function new(%s) {}
        static function build(data:Data):Main {
          return new Main(%s);
        }
      }
      """.formatted(repeated("?f%d:Bool", ", "), repeated("p%d:Bool", ", "), repeated("data.f%d == true", ", "));
    assertPipelineRunsAtMost(1_000, source);
  }

  @Test
  @DisplayName("a call to a missing method feeding later calls")
  public void testACallToAMissingMethodFeedingLaterCalls() {
    String source = """
      class Item { public function new() {} }
      class Main {
        static function take(id:Int, other:Dynamic):Int { return id; }
        static function run(item:Item):Void {
          var v0 = take(item.missing().alsoMissing(), 0);
          %s
        }
      }
      """.formatted(IntStream.range(1, ARGUMENTS)
                      .mapToObj(i -> "var v%d = take(item.missing().alsoMissing(), take(v%d, item.missing()));".formatted(i, i - 1))
                      .collect(Collectors.joining("\n    ")));
    assertPipelineRunsAtMost(10_000, source);
  }

  private static String repeated(String format, String separator) {
    return IntStream.range(0, ARGUMENTS).mapToObj(format::formatted).collect(Collectors.joining(separator));
  }

  private void assertPipelineRunsAtMost(int bound, String source) {
    myFixture.configureByText("Main.hx", source);
    HaxeResolver resolver = HaxeResolver.getInstance(getProject());
    int before = resolver.pipelineRuns();
    myFixture.doHighlighting();
    int runs = resolver.pipelineRuns() - before;
    assertTrue(runs <= bound, "pipeline runs: " + runs);
  }
}
