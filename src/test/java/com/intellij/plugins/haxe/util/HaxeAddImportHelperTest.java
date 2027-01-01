package com.intellij.plugins.haxe.util;

import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.plugins.haxe.HaxeLightFixtureTestCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Add import helper")
public class HaxeAddImportHelperTest extends HaxeLightFixtureTestCase {
  private static final String IMPORTS_THEN_DEAD_BRANCH = """
    package;
    import pkg.A;%s
    #if macro
    import pkg.B;
    #end
    class Main {}
    """;

  @Override
  protected String getBasePath() {
    return "";
  }

  @Test
  @DisplayName("an import goes after the last live one, not into an inactive branch")
  public void testAnImportGoesAfterTheLastLiveOne() {
    myFixture.configureByText("Main.hx", IMPORTS_THEN_DEAD_BRANCH.formatted(""));
    WriteCommandAction.runWriteCommandAction(getProject(), () -> {
      HaxeAddImportHelper.addImport("pkg.C", myFixture.getFile());
    });
    myFixture.checkResult(IMPORTS_THEN_DEAD_BRANCH.formatted("\nimport pkg.C;"));
  }

  @Test
  @DisplayName("a using goes after the last live import, not into an inactive branch")
  public void testAUsingGoesAfterTheLastLiveImport() {
    myFixture.configureByText("Main.hx", IMPORTS_THEN_DEAD_BRANCH.formatted(""));
    WriteCommandAction.runWriteCommandAction(getProject(), () -> {
      HaxeAddImportHelper.addUsing("pkg.C", myFixture.getFile());
    });
    myFixture.checkResult(IMPORTS_THEN_DEAD_BRANCH.formatted("\n\nusing pkg.C;"));
  }
}
