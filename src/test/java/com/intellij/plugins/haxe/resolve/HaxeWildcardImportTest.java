package com.intellij.plugins.haxe.resolve;

import com.intellij.codeInsight.daemon.impl.HighlightInfo;
import com.intellij.plugins.haxe.HaxeToolkitLightFixtureTestCase;
import com.intellij.plugins.haxe.ide.inspections.resolve.HaxeUnresolvedSymbolInspection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Resolve: wildcard imports")
public class HaxeWildcardImportTest extends HaxeToolkitLightFixtureTestCase {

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
  @DisplayName("an import naming a type wins over a wildcard further down")
  public void testNamedImportWinsOverLaterWildcard() {
    myFixture.addFileToProject("one/Ranked.hx", "package one; class Ranked { public var inOne:Int; public function new() {} }");
    myFixture.addFileToProject("one/Holder.hx", "package one; class Holder {} class Ranked { public var inOne:Int; public function new() {} }");
    myFixture.addFileToProject("two/Ranked.hx", "package two; class Ranked { public var inTwo:Int; public function new() {} }");
    String use = "%s class Main { static function f(r:Ranked):Int { return r.%s; } }";

    assertUnresolved(use.formatted("import one.Ranked; import two.*;", "inOne"));
    assertUnresolved(use.formatted("import two.*; import one.Ranked;", "inOne"));
    assertUnresolved(use.formatted("import two.Ranked; import one.Ranked;", "inOne"));
    assertUnresolved(use.formatted("import one.Holder.Ranked; import two.*;", "inOne"));
    assertUnresolved(use.formatted("import one.*; import two.*;", "inTwo"));
    assertUnresolved(use.formatted("import one.Ranked; import two.*;", "inTwo"), "inTwo");

    myFixture.addFileToProject("import.hx", "import one.Ranked;");
    assertUnresolved(use.formatted("import two.*;", "inOne"));
    assertUnresolved(use.formatted("import two.Ranked;", "inTwo"));
  }

  @Test
  @DisplayName("import pack.* brings types, not the values of the enums in the package")
  public void testPackageWildcardBringsNoEnumValues() {
    myFixture.addFileToProject("paint/Kind.hx", "package paint; enum abstract Kind(Int) { var String = 1; var Plain = 2; }");
    myFixture.addFileToProject("paint/Shade.hx", "package paint; enum Shade { Array; Dark; }");
    String use = "import %s; class Main { static function f() { trace(%s); } }";

    assertUnresolved(use.formatted("paint.*", "String.fromCharCode(65)"));
    assertUnresolved(use.formatted("paint.*", "new Array<Int>()"));
    assertUnresolved(use.formatted("paint.*", "Shade.Dark"));
    assertUnresolved(use.formatted("paint.Kind", "Plain"));
    assertUnresolved(use.formatted("paint.Shade.*", "Dark"));
    assertUnresolved(use.formatted("paint.*", "Dark"), "Dark");
    assertUnresolved(use.formatted("paint.*", "Plain"), "Plain");
  }

  private void assertUnresolved(String source, String... names) {
    myFixture.configureByText("Main.hx", source);
    List<String> unresolved = myFixture.doHighlighting().stream()
      .filter(info -> "Unresolved symbol".equals(info.getDescription()))
      .map(HighlightInfo::getText)
      .toList();
    assertEquals(List.of(names), unresolved, source);
  }
}
