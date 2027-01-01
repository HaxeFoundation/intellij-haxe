package com.intellij.plugins.haxe.v2.buildsystem;

import com.intellij.plugins.haxe.buildsystem.lime.LimeProjectShape;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeDefine;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeLibDependency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Build system: project xml parser")
public class ProjectXmlParserTest {

  private static final String STAX_FACTORY_PROPERTY = "javax.xml.stream.XMLInputFactory";

  @Test
  @DisplayName("collects haxelibs and defines")
  public void collectsHaxelibsAndDefines() {
    HaxeBuildFileInfo info = ProjectXmlParser.parse("""
      <?xml version="1.0" encoding="utf-8"?>
      <project>
        <meta title="Example" package="com.example.app"/>
        <haxelib name="openfl" version="9.2.0"/>
        <haxelib name="actuate"/>
        <haxedef name="no-traces"/>
        <define name="fdb" if="debug"/>
        <haxedef name="source-map" value="on"/>
      </project>
      """);

    assertNull(info.target());
    assertEquals(List.of(new HaxeLibDependency("openfl", "9.2.0"), new HaxeLibDependency("actuate", null)),
                 info.libraries());
    assertEquals(List.of(new HaxeDefine("no-traces", null), new HaxeDefine("fdb", null), new HaxeDefine("source-map", "on")),
                 info.defines());
  }

  @Test
  @DisplayName("empty version attribute becomes null")
  public void emptyVersionAttributeBecomesNull() {
    HaxeBuildFileInfo info = ProjectXmlParser.parse("<project><haxelib name=\"lime\" version=\"\"/></project>");
    assertEquals(List.of(new HaxeLibDependency("lime", null)), info.libraries());
  }

  @Test
  @DisplayName("malformed xml keeps entries parsed so far")
  public void malformedXmlKeepsEntriesParsedSoFar() {
    HaxeBuildFileInfo info = ProjectXmlParser.parse("""
      <project>
        <haxelib name="openfl"/>
        <haxelib name="broken"
      """);
    assertEquals(List.of(new HaxeLibDependency("openfl", null)), info.libraries());
  }

  @Test
  @DisplayName("a raw less than in a condition keeps the parse going")
  public void testARawLessThanInAConditionKeepsTheParseGoing() {
    // the tools read attribute values up to the closing quote; XML forbids the raw <
    HaxeBuildFileInfo info = ProjectXmlParser.parse("""
      <extension>
        <log error="Haxe ${haxe_ver} is too old" if="${haxe_ver < 4.0}" />
        <haxelib name="lime" />
      </extension>
      """);

    assertEquals(List.of(new HaxeLibDependency("lime", null)), info.libraries());
  }

  @Test
  @DisplayName("an undeclared element prefix keeps the parse going")
  public void testAnUndeclaredElementPrefixKeepsTheParseGoing() {
    HaxeBuildFileInfo info = withIdeStaxParser(() -> ProjectXmlParser.parse("""
      <project>
        <config:android target-sdk-version="29"/>
        <haxelib name="openfl" />
      </project>
      """));

    assertEquals(List.of(new HaxeLibDependency("openfl", null)), info.libraries());
  }

  @Test
  @DisplayName("a project with a prefixed config element is an openfl project")
  public void testAProjectWithAPrefixedConfigElementIsAnOpenflProject() {
    LimeProjectShape shape = withIdeStaxParser(() -> ProjectXmlParser.parseShape("""
      <project>
        <config:air sdk-version="32.0" />
        <source path="Source" />
        <haxelib name="openfl" />
      </project>
      """));

    assertTrue(shape.isOpenfl());
  }

  /**
   * Runs the parse with the StAX implementation the IDE registers. Unit tests
   * otherwise pick up a different one, which accepts prefixes the IDE's rejects.
   */
  private static <T> T withIdeStaxParser(Supplier<T> parse) {
    String previous = System.setProperty(STAX_FACTORY_PROPERTY, "com.fasterxml.aalto.stax.InputFactoryImpl");
    try {
      return parse.get();
    }
    finally {
      if (previous == null) System.clearProperty(STAX_FACTORY_PROPERTY);
      else System.setProperty(STAX_FACTORY_PROPERTY, previous);
    }
  }

  @Test
  @DisplayName("parses app file attribute")
  public void parsesAppFileAttribute() {
    String appFile = ProjectXmlParser.parseAppFile("""
      <?xml version="1.0" encoding="utf-8"?>
      <project>
        <meta title="Nyan Cat"/>
        <app main="Main" path="Export" file="NyanCat"/>
      </project>
      """);
    assertEquals("NyanCat", appFile);
  }

  @Test
  @DisplayName("app without file attribute yields null")
  public void appWithoutFileAttributeYieldsNull() {
    assertNull(ProjectXmlParser.parseAppFile("<project><app main=\"Main\" path=\"Export\"/></project>"));
  }

  @Test
  @DisplayName("collects source and classpath elements")
  public void collectsSourceAndClasspathElements() {
    HaxeBuildFileInfo info = ProjectXmlParser.parse("""
      <?xml version="1.0" encoding="utf-8"?>
      <project>
        <source path="src"/>
        <source path="gen"/>
        <classpath name="legacy-src"/>
      </project>
      """);
    assertEquals(List.of("src", "gen", "legacy-src"), info.classpaths());
  }

  @Test
  @DisplayName("parses app path attribute")
  public void parsesAppPathAttribute() {
    String appPath = ProjectXmlParser.parseAppPath("""
      <?xml version="1.0" encoding="utf-8"?>
      <project>
        <app main="Main" path="Export" file="NyanCat"/>
      </project>
      """);
    assertEquals("Export", appPath);
  }

  @Test
  @DisplayName("collects include paths regardless of conditions except haxelib includes")
  public void collectsIncludePathsRegardlessOfConditionsExceptHaxelibIncludes() {
    List<String> includes = ProjectXmlParser.parseIncludePaths("""
      <project>
        <include path="defs.xml"/>
        <include path="conf" if="html5"/>
        <include name="legacy.xml" unless="debug"/>
        <include haxelib="openfl"/>
        <include path=""/>
        <assets path="img"/>
      </project>
      """);
    assertEquals(List.of("defs.xml", "conf", "legacy.xml"), includes);
  }

  @Test
  @DisplayName("collects the paths of assets, icons, templates and libraries")
  public void collectsThePathsOfAssetsIconsTemplatesAndLibraries() {
    List<String> paths = ProjectXmlParser.parseAssetPaths("""
      <project>
        <source path="src"/>
        <assets path="img" rename="images" if="html5"/>
        <icon path="icon.svg"/>
        <template path="Main.java" rename="src/Main.java"/>
        <templatePath name="templates"/>
        <library path="hero.swf" preload="false"/>
        <assets embed="false"/>
      </project>
      """);
    assertEquals(List.of("img", "icon.svg", "Main.java", "templates", "hero.swf"), paths);
  }

  @Test
  @DisplayName("external entities are not resolved")
  public void externalEntitiesAreNotResolved() {
    HaxeBuildFileInfo info = ProjectXmlParser.parse("""
      <?xml version="1.0"?>
      <!DOCTYPE project [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
      <project><haxelib name="&xxe;"/></project>
      """);
    assertTrue(info.libraries().isEmpty());
  }
}
