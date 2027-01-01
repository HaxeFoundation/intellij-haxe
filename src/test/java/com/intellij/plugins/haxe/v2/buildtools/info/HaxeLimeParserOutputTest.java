package com.intellij.plugins.haxe.v2.buildtools.info;

import com.intellij.plugins.haxe.config.HaxeTarget;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeDefine;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFileInfo.HaxeLibDependency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Build tools: lime parser tool output")
public class HaxeLimeParserOutputTest {

  @Test
  @DisplayName("full output maps haxedefs libraries sources and app")
  public void fullOutputMapsHaxedefsLibrariesSourcesAndApp() {
    String json = """
      {
        "defines": {"lime": "8.0.2", "windows": "1", "expect-lime-version": "7.7.0+"},
        "haxedefs": {"tools": "8.0.2", "flagOnly": "", "windows": ""},
        "remaps": {"flash": "openfl"},
        "macros": ["keep('a')"],
        "haxelibs": [{"name": "lime", "version": "8.0.2"}, {"name": "local"}],
        "sources": ["src", "gen"],
        "app": {"path": "Export", "file": "Game"},
        "futureField": {"ignored": true}
      }""";

    HaxeBuildFileInfo info = HaxeLimeProjectInfoService.parseToolOutput(json, "windows");

    assertNotNull(info);
    assertEquals(HaxeTarget.CPP, info.target());
    assertEquals("Export/windows/bin/Game.exe", info.targetOutput());
    assertEquals(List.of(new HaxeDefine("tools", "8.0.2"), new HaxeDefine("flagOnly", null), new HaxeDefine("windows", null)),
                 info.defines());
    assertEquals(List.of(new HaxeLibDependency("lime", "8.0.2"), new HaxeLibDependency("local", null)), info.libraries());
    assertEquals(List.of("src", "gen"), info.classpaths());
    assertEquals(Map.of("flash", "openfl"), info.packageRemaps());
    assertEquals(List.of("keep('a')"), info.macros());
  }

  @Test
  @DisplayName("condition only defines are not mapped")
  public void conditionOnlyDefinesAreNotMapped() {
    // <set> names and target seeds live in the tool's `defines`; only the -D set reaches the IDE
    String json = """
      {"defines": {"expect-lime-version": "7.7.0+", "html5": "1", "lime-flag": ""}, "haxedefs": {"lime-flag": "", "html5": ""}}
      """;

    HaxeBuildFileInfo info = HaxeLimeProjectInfoService.parseToolOutput(json, "html5");

    assertNotNull(info);
    assertEquals(List.of(new HaxeDefine("lime-flag", null), new HaxeDefine("html5", null)), info.defines());
  }

  @Test
  @DisplayName("empty object yields defaults")
  public void emptyObjectYieldsDefaults() {
    HaxeBuildFileInfo info = HaxeLimeProjectInfoService.parseToolOutput("{}", "hl");

    assertNotNull(info);
    // lime's default export root is "bin" - "Export" is only a template convention
    assertEquals("bin/hl/obj/ApplicationMain.hl", info.targetOutput());
    assertTrue(info.defines().isEmpty());
    assertTrue(info.libraries().isEmpty());
    assertTrue(info.classpaths().isEmpty());
    assertTrue(info.packageRemaps().isEmpty());
  }

  @Test
  @DisplayName("configured output directory relocates the target output")
  public void configuredOutputDirectoryRelocatesTheTargetOutput() {
    String json = """
      {
        "app": {"path": "Export", "file": "Game"},
        "config": {"air.output-directory": "airdist", "flash.output-directory": "swf"}
      }""";

    HaxeBuildFileInfo airInfo = HaxeLimeProjectInfoService.parseToolOutput(json, "air");
    HaxeBuildFileInfo html5Info = HaxeLimeProjectInfoService.parseToolOutput(json, "html5");

    assertNotNull(airInfo);
    assertEquals("Export/airdist/bin/Game.swf", airInfo.targetOutput());
    assertNotNull(html5Info);
    // only the target's own key applies
    assertEquals("Export/html5/bin/Game.js", html5Info.targetOutput());
  }

  @Test
  @DisplayName("malformed output yields null")
  public void malformedOutputYieldsNull() {
    assertNull(HaxeLimeProjectInfoService.parseToolOutput("not json at all", "hl"));
  }
}
