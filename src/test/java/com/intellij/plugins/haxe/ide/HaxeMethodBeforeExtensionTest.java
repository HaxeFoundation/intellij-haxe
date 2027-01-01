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

@DisplayName("Annotation: methods named like an extension")
public class HaxeMethodBeforeExtensionTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("a lambda's parameter finds its own method, not the extension every enum has")
  public void testMethodNamedLikeAnEnumExtension() {
    assertFoundInEveryOrder(List.of("x.equals"), """
      class Binding { public function equals(other:Binding):Bool return false; }
      class Main {
        var bindings:Array<Binding>;
        static function rename(bindings:Array<Binding>):Array<Binding> return bindings;
        function f(kept:Array<Binding>) {
          for (binding in rename(kept))
            if (!Lambda.exists(bindings, x -> x.equals(binding))) trace(binding);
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
