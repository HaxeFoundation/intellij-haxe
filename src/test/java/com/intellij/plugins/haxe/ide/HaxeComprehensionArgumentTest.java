package com.intellij.plugins.haxe.ide;

import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import com.intellij.openapi.application.WriteAction;
import com.intellij.plugins.haxe.lang.psi.HaxeReferenceExpression;
import com.intellij.plugins.haxe.model.evaluator.HaxeCallExpressionEvaluatorCacheService;
import com.intellij.plugins.haxe.model.evaluator.HaxeExpressionEvaluatorCacheService;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import com.intellij.psi.impl.PsiModificationTrackerImpl;
import com.intellij.psi.util.PsiModificationTracker;
import com.intellij.psi.util.PsiTreeUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DisplayName("Annotation: array comprehensions as arguments")
public class HaxeComprehensionArgumentTest extends HaxeToolkitLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
  }

  @Test
  @DisplayName("a lambda's parameter typed from an array comprehension in the same call")
  public void testLambdaParameterFromAnArrayComprehension() {
    assertFoundInEveryOrder(List.of("x.group", "m.group"), """
      class Match { public function group(n:Int):String return ""; }
      class Pattern { public function new() {} public function matches(s:String):Array<Match> return []; }
      class Main {
        static final WORD = new Pattern();
        static function sortBy<T>(items:Array<T>, key:T->String):Array<T> return items;
        static function f(source:String, known:Map<String, String>) {
          for (m in sortBy([for (x in WORD.matches(source)) if (known.exists(x.group(2))) x], x -> x.group(1)))
            trace(known.get(m.group(2)));
        }
      }
      """);
  }

  @Test
  @DisplayName("the result of a call typed from an array comprehension in its arguments")
  public void testResultFromAnArrayComprehension() {
    assertFoundInEveryOrder(List.of("x.group", "first.group"), """
      class Match { public function group(n:Int):String return ""; }
      class Pattern { public function new() {} public function matches(s:String):Array<Match> return []; }
      class Main {
        static final WORD = new Pattern();
        static function firstBy<T>(items:Array<T>, key:T->String):T return items[0];
        static function f(source:String) {
          var first = firstBy([for (x in WORD.matches(source)) x], x -> x.group(1));
          trace(first.group(2));
        }
      }
      """);
  }

  private void assertFoundInEveryOrder(List<String> names, String source) {
    PsiFile file = myFixture.configureByText("Main.hx", source);
    List<HaxeReferenceExpression> references = new ArrayList<>(PsiTreeUtil.findChildrenOfType(file, HaxeReferenceExpression.class));
    for (int order = 0; order < 24; order++) {
      Collections.shuffle(references, new Random(order));
      WriteAction.run(() -> ((PsiModificationTrackerImpl)PsiModificationTracker.getInstance(getProject())).incCounter());
      myFixture.getPsiManager().dropPsiCaches();
      getProject().getService(HaxeCallExpressionEvaluatorCacheService.class).clearCaches();
      getProject().getService(HaxeExpressionEvaluatorCacheService.class).clearCaches();
      for (HaxeReferenceExpression reference : references) {
        PsiElement target = reference.resolve();
        if (names.contains(reference.getText())) {
          assertNotNull(target, reference.getText() + ", order " + order);
          assertEquals(file, target.getContainingFile(), reference.getText() + ", order " + order);
        }
      }
    }
  }
}
