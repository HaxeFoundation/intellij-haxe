package com.intellij.plugins.haxe.ide.injection;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.codeInsight.intention.IntentionAction;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.util.TextRange;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.lang.psi.HaxeRegularExpressionLiteral;
import com.intellij.psi.ElementManipulators;
import com.intellij.psi.util.PsiTreeUtil;
import org.intellij.lang.regexp.inspection.RegExpSimplifiableInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DisplayName("Injection: regular expression literals")
public class HaxeRegularExpressionInjectionTest extends HaxeToolkitLightFixtureTestCase {
  private static final String SOURCE = "class Main { static var pattern = %s; }";

  @Override
  protected String getBasePath() {
    return "";
  }

  @Test
  @DisplayName("the simplify hint suggests a pattern, not the whole literal")
  public void testTheSimplifyHintSuggestsAPatternNotTheWholeLiteral() {
    myFixture.enableInspections(new RegExpSimplifiableInspection());
    myFixture.configureByText("Main.hx", SOURCE.formatted("~/[\\<caret>\\]/g"));

    List<String> hints = myFixture.doHighlighting().stream()
      .map(HighlightInfo::getDescription)
      .filter(description -> description != null && description.contains("simplified"))
      .toList();
    assertEquals(List.of("'[\\\\]' can be simplified to '\\\\'"), hints);

    IntentionAction fix = myFixture.findSingleIntention("Replace with '\\\\'");
    myFixture.launchAction(fix);
    myFixture.checkResult(SOURCE.formatted("~/\\\\/g"));
  }

  @Test
  @DisplayName("a new pattern keeps the delimiters, the flags and its own escapes")
  public void testANewPatternKeepsTheDelimitersTheFlagsAndItsOwnEscapes() {
    assertEquals("~/x+/gi", patternReplaced("~/a/gi", "x+"));
    assertEquals("~/a\\/b/g", patternReplaced("~/a/g", "a/b"));
    assertEquals("~/a\\/b/g", patternReplaced("~/a/g", "a\\/b"));
    assertEquals("~/\\\\\\/b/g", patternReplaced("~/a/g", "\\\\/b"));
  }

  private String patternReplaced(String literal, String newPattern) {
    myFixture.configureByText("Main.hx", SOURCE.formatted(literal));
    HaxeRegularExpressionLiteral regex = PsiTreeUtil.findChildOfType(myFixture.getFile(), HaxeRegularExpressionLiteral.class);
    assertNotNull(regex);
    assertEquals(TextRange.from(2, literal.lastIndexOf('/') - 2), ElementManipulators.getValueTextRange(regex));
    HaxeRegularExpressionLiteral replaced =
      WriteCommandAction.writeCommandAction(getProject()).compute(() -> ElementManipulators.handleContentChange(regex, newPattern));
    return replaced.getText();
  }
}
