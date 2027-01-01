package com.intellij.plugins.haxe.ide.inspections;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.HaxeCodeInsightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.style.HaxePackageNameInspection;
import com.intellij.testFramework.PsiTestUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Inspections: package name")
public class HaxePackageNameInspectionTest extends HaxeCodeInsightFixtureTestCase {

  @Override
  protected String getBasePath() {
    return "";
  }

  @Override
  protected boolean toAddSourceRoot() {
    return false;
  }

  @Override
  protected void setUp() throws Exception {
    useHaxeToolkit();
    super.setUp();
    myFixture.enableInspections(HaxePackageNameInspection.class);
  }

  @Test
  @DisplayName("the package is measured from a source root, and not at all without one")
  public void testPackageOutsideEverySourceRoot() throws Exception {
    addSourceRoot("src");
    assertEquals(List.of(), errorsIn("tools/script/Helper.hx", "package tools;\n\nclass Helper {}"));
    assertEquals(List.of(), errorsIn("tools/script/Helper.hx", "package;\n\nclass Helper {}"));
    assertEquals(List.of("Package name 'Tools' must start with a lower case character"),
                 errorsIn("tools/script/Helper.hx", "package Tools;\n\nclass Helper {}"));
    assertEquals(List.of(), errorsIn("src/Top.hx", "package;\n\nclass Top {}"));
    assertEquals(List.of(), errorsIn("src/actor/Hero.hx", "package actor;\n\nclass Hero {}"));
    assertEquals(List.of("Invalid package name! '' should be 'actor'"), errorsIn("src/actor/Hero.hx", "package;\n\nclass Hero {}"));
  }

  @Test
  @DisplayName("the package may start at a build's class path below the source root")
  public void testPackageStartsAtABuildsClassPath() throws Exception {
    addSourceRoot("tests");
    assertEquals(List.of("Invalid package name! 'haxe.ds' should be 'shim.haxe.ds'"),
                 errorsIn("tests/shim/haxe/ds/WeakMap.hx", "package haxe.ds;\n\nclass WeakMap {}"));

    myFixture.addFileToProject("tests.hxml", "-cp tests\n-cp tests/shim\n-main Main\n--interp\n");
    assertEquals(List.of(), errorsIn("tests/shim/haxe/ds/WeakMap.hx", "package haxe.ds;\n\nclass WeakMap {}"));
    assertEquals(List.of(), errorsIn("tests/unit/Case.hx", "package unit;\n\nclass Case {}"));
    assertEquals(List.of("Invalid package name! 'ds' should be 'shim.haxe.ds'"),
                 errorsIn("tests/shim/haxe/ds/WeakMap.hx", "package ds;\n\nclass WeakMap {}"));
  }

  private void addSourceRoot(String path) throws Exception {
    Module module = myFixture.getModule();
    PsiTestUtil.addSourceRoot(module, myFixture.getTempDirFixture().findOrCreateDir(path));
  }

  private List<String> errorsIn(String path, String source) {
    VirtualFile existing = myFixture.getTempDirFixture().getFile(path);
    if (existing == null) {
      myFixture.configureFromExistingVirtualFile(myFixture.addFileToProject(path, source).getVirtualFile());
    }
    else {
      myFixture.saveText(existing, source);
      myFixture.configureFromExistingVirtualFile(existing);
    }
    List<String> errors = new ArrayList<>();
    for (HighlightInfo info : myFixture.doHighlighting(HighlightSeverity.ERROR)) {
      errors.add(info.getDescription());
    }
    return errors;
  }
}
