package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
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

@DisplayName("Annotation: type parameters inside structures")
public class HaxeStructureTypeParametersTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("structures that hold the type parameters of their class or method")
  public void testStructuresHoldingTypeParameters() {
    assertOnlyNopeIsUnknown("for (pair in d.pairs()) { pair.value.copy(); pair.value.nope(); pair.key.length; }", "d:Dict<Array<Int>>");
    assertOnlyNopeIsUnknown("for (pair in d.pairs()) { d.set(pair.key, pair.value.copy()); pair.value.nope; }", "d:Dict<Array<Int>>");
    assertOnlyNopeIsUnknown("""
                              for (outer in orderBy(d.pairs(), (a, b) -> a.key.length - b.key.length))
                                for (inner in orderBy(outer.value.pairs(), (a, b) -> a.key.length - b.key.length))
                                  inner.value.nope;
                              """, "d:Dict<Dict<String>>");
  }

  @Test
  @DisplayName("the type parameter of a method inside the structure it returns")
  public void testStructureReturnedByAGenericMethod() {
    assertFoundInEveryOrder(List.of("one(m).items[0].hit", "kept.items[0].hit", "many(m)[0].items[0].hit", "each.item.hit", "outside(m)[0].items[0].hit"), """
      class Match { public function hit():Void {} }
      function outside<T>(item:T):Array<{items:Array<T>}> return [{items: [item]}];
      class Main {
        static function one<T>(item:T):{items:Array<T>} return {items: [item]};
        static function many<T>(item:T):Array<{items:Array<T>}> return [one(item)];
        static function pairs<T>(item:T):Array<{item:T}> return [{item: item}];
        static function f(m:Match) {
          outside(m)[0].items[0].hit();
          one(m).items[0].hit();
          var kept = one(m);
          kept.items[0].hit();
          many(m)[0].items[0].hit();
          for (each in pairs(m)) each.item.hit();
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

  private void assertOnlyNopeIsUnknown(String statements, String parameters) {
    assertUnknown("""
                    class Main {
                      static function orderBy<T>(items:Array<T>, compare:T->T->Int):Array<T> return items;
                      static function f(%s) {
                        %s
                      }
                    }
                    """.formatted(parameters, statements), "nope");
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
