package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import com.intellij.psi.PsiFile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Annotation: imports of files created later")
public class HaxeImportOfLaterFileTest extends HaxeToolkitLightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    myFixture.enableInspections(HaxeUnresolvedSymbolInspection.class);
  }

  @Test
  @DisplayName("a file created later resolves the import that names it")
  public void testImportOfAFileCreatedLater() {
    assertResolvedOnceLateExists("import app.Late;");
  }

  @Test
  @DisplayName("a file created later resolves through a wildcard import of its package")
  public void testWildcardImportOfAFileCreatedLater() {
    assertResolvedOnceLateExists("import app.*;");
  }

  private void assertResolvedOnceLateExists(String importStatement) {
    myFixture.addFileToProject("app/Other.hx", "package app; class Other {}");
    PsiFile user = myFixture.addFileToProject("user/User.hx", "package user;\n" + importStatement + "\nclass User { var late:Late; }");
    myFixture.openFileInEditor(user.getVirtualFile());
    assertTrue(unresolvedNames().contains("Late"));

    myFixture.addFileToProject("app/Late.hx", "package app; class Late {}");

    assertEquals(List.of(), unresolvedNames());
  }

  private List<String> unresolvedNames() {
    return myFixture.doHighlighting().stream()
      .filter(info -> info.getDescription() != null && info.getDescription().startsWith("Unresolved"))
      .map(HighlightInfo::getText)
      .toList();
  }
}
