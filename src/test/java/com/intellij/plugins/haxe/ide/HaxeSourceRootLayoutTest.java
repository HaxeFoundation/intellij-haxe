package com.intellij.plugins.haxe.ide;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.lang.annotation.HighlightSeverity;
import com.intellij.openapi.module.Module;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.HaxeCodeInsightFixtureTestCase;
import com.intellij.testFramework.PsiTestUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Annotation: source root layouts")
public class HaxeSourceRootLayoutTest extends HaxeCodeInsightFixtureTestCase {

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
    myFixture.enableInspections(HaxeInspectionTestTools.semanticInspections(null));
  }

  @Test
  @DisplayName("a base class two source roots declare")
  public void testBaseClassTwoSourceRootsDeclare() throws Exception {
    addSourceRoot("src");
    addSourceRoot("overrides");
    myFixture.addFileToProject("src/Root.hx", "class Root { public function new() {} }");
    myFixture.addFileToProject("src/Base.hx", "class Base extends Root {}");
    myFixture.addFileToProject("overrides/Base.hx", "class Base extends Root {}");
    myFixture.addFileToProject("src/LeafA.hx", "class LeafA extends Base {}");
    myFixture.addFileToProject("src/LeafB.hx", "class LeafB extends Base {}");
    myFixture.addFileToProject("src/Other.hx", "class Other extends Root {}");
    StringBuilder rejected = new StringBuilder();
    for (String function : List.of(
      "f(n:Int):Base { return switch n { case 0: new LeafA(); case _: new LeafA(); } }",
      "f(n:Int):Base { return switch n { case 0: new LeafA(); case _: new LeafB(); } }",
      "f(n:Int):Base { var r = switch n { case 0: new LeafA(); case _: new LeafB(); }; return r; }",
      "f():Array<Base> { var a:Array<Base> = [new LeafA(), new LeafB()]; return a; }",
      "f(n:Int):Null<Base> { var r:Null<Base> = switch n { case 0: null; case _: new LeafA(); }; return r; }",
      "f():Base { return new LeafA(); }",
      "f(flag:Bool):Base { return if (flag) new LeafA() else new LeafB(); }",
      "f(flag:Bool):Base { return flag ? new LeafA() : new LeafB(); }",
      "f(n:Int):Base { return cast switch n { case 0: new LeafA(); case _: new LeafB(); }; }")) {
      List<String> errors = errorsIn("overrides/Main.hx", "class Main { static function " + function + " }");
      if (!errors.isEmpty()) rejected.append(function).append("  => ").append(errors).append("\n");
    }
    assertEquals("", rejected.toString());

    String unrelated = "class Main { static function f(n:Int):Base { return switch n { case 0: new LeafA(); case _: new Other(); } } }";
    assertEquals(List.of("Incompatible type: Root should be Base"), errorsIn("overrides/Main.hx", unrelated));
  }

  @Test
  @DisplayName("@:access to a class two source roots declare")
  public void testAccessToAClassTwoSourceRootsDeclare() throws Exception {
    addSourceRoot("overrides");
    addSourceRoot("src");
    for (String root : List.of("overrides", "src")) {
      myFixture.addFileToProject(root + "/lib/Context.hx", "package lib;\nclass Context { public function new() {} private var gl:Int; }");
      myFixture.addFileToProject(root + "/lib/SubContext.hx", "package lib;\nclass SubContext extends Context {}");
    }
    String user = "package lib;\n%sclass User { static function f(c:%s):Int return c.gl; }";
    for (String path : List.of("overrides/lib/User.hx", "src/lib/User.hx")) {
      assertEquals(List.of(), errorsIn(path, user.formatted("@:access(lib.Context) ", "Context")));
      assertEquals(List.of(), errorsIn(path, user.formatted("@:access(lib.Context) ", "SubContext")));
      assertEquals(List.of("Cannot access private field gl"), errorsIn(path, user.formatted("", "Context")));
    }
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
