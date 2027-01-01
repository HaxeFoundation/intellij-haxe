package com.intellij.plugins.haxe.v2.buildtools.context;

import com.intellij.openapi.project.DumbService;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.plugins.haxe.lang.psi.HaxeClass;
import com.intellij.plugins.haxe.lang.psi.HaxeFile;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildInputs;
import com.intellij.plugins.haxe.v2.buildtools.HaxeKnownBuildFiles;
import com.intellij.plugins.haxe.v2.buildtools.info.HaxeEffectiveBuildFileInfo;
import com.intellij.psi.impl.cache.CacheManager;
import com.intellij.psi.search.GlobalSearchScope;
import com.intellij.psi.search.UsageSearchContext;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import com.intellij.psi.util.PsiModificationTracker;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class HaxeGlobalBuildMacros {

  private static final String BUILD_META = "\\s*@:build\\b(?:\\\\.|(?!\\k<quote>).)*";
  private static final Pattern GLOBAL_METADATA = Pattern.compile(
    "\\baddGlobalMetadata\\(\\s*([\"'])(?<path>[^\"']*)\\1\\s*,\\s*(?<quote>[\"'])" + BUILD_META + "\\k<quote>"
    + "\\s*(?:,\\s*(?<recursive>true|false)\\s*(?:,\\s*(?<types>true|false))?)?");
  private static final Pattern TYPE_METADATA = Pattern.compile(
    "\\baddMetadata\\(\\s*(?<quote>[\"'])" + BUILD_META + "\\k<quote>\\s*,\\s*([\"'])(?<path>[^\"']+)\\2\\s*\\)");

  private static final List<String> METADATA_CALLS = List.of("addGlobalMetadata", "addMetadata");

  private HaxeGlobalBuildMacros() {
  }

  record Target(@NotNull String path, boolean recursive) {

    boolean covers(@NotNull String qualifiedName) {
      if (qualifiedName.equals(path)) return true;
      String prefix = path.isEmpty() ? "" : path + ".";
      return qualifiedName.startsWith(prefix) && (recursive || qualifiedName.indexOf('.', prefix.length()) < 0);
    }
  }

  public static boolean rewrite(@NotNull HaxeClass haxeClass) {
    Project project = haxeClass.getProject();
    List<Target> targets = Stream.concat(targets(project).stream(), targetsInSource(project).stream()).toList();
    if (targets.isEmpty()) return false;
    String qualifiedName = haxeClass.getQualifiedName();
    return qualifiedName != null && targets.stream().anyMatch(target -> target.covers(qualifiedName));
  }

  public static boolean isRunByBuild(@NotNull HaxeClass haxeClass) {
    String qualifiedName = haxeClass.getQualifiedName();
    return qualifiedName != null && macros(haxeClass.getProject()).stream().anyMatch(macro -> isCallOnClass(macro, qualifiedName));
  }

  private static boolean isCallOnClass(@NotNull String macro, @NotNull String qualifiedName) {
    int arguments = macro.indexOf('(');
    return arguments > 0 && StringUtil.getPackageName(macro.substring(0, arguments).trim()).equals(qualifiedName);
  }

  @NotNull
  private static List<String> macros(@NotNull Project project) {
    return CachedValuesManager.getManager(project).getCachedValue(project, () -> {
      List<String> macros = HaxeKnownBuildFiles.all(project).stream()
        .flatMap(buildFile -> HaxeEffectiveBuildFileInfo.of(project, buildFile).macros().stream())
        .distinct()
        .toList();
      return CachedValueProvider.Result.create(macros, HaxeBuildInputs.getInstance(project).dependencies());
    });
  }

  @NotNull
  private static List<Target> targetsInSource(@NotNull Project project) {
    if (DumbService.isDumb(project)) return List.of();
    return CachedValuesManager.getManager(project).getCachedValue(project, () -> {
      GlobalSearchScope scope = GlobalSearchScope.allScope(project);
      List<Target> targets = METADATA_CALLS.stream()
        .flatMap(call -> Arrays.stream(CacheManager.getInstance(project).getFilesWithWord(call, UsageSearchContext.IN_CODE, scope, true)))
        .filter(HaxeFile.class::isInstance)
        .distinct()
        .flatMap(file -> targetsOf(file.getText()).stream())
        .filter(target -> !target.path().isEmpty())
        .distinct()
        .toList();
      return CachedValueProvider.Result.create(targets, PsiModificationTracker.MODIFICATION_COUNT);
    });
  }

  @NotNull
  private static List<Target> targets(@NotNull Project project) {
    return CachedValuesManager.getManager(project).getCachedValue(project, () -> {
      List<Target> targets = macros(project).stream().flatMap(macro -> targetsOf(macro).stream()).distinct().toList();
      return CachedValueProvider.Result.create(targets, HaxeBuildInputs.getInstance(project).dependencies());
    });
  }

  @NotNull
  static List<Target> targetsOf(@NotNull String code) {
    Stream<Target> global = GLOBAL_METADATA.matcher(code).results()
      .filter(call -> !"false".equals(call.group("types")))
      .map(call -> new Target(call.group("path"), !"false".equals(call.group("recursive"))));
    Stream<Target> single = TYPE_METADATA.matcher(code).results().map(call -> new Target(call.group("path"), false));
    return Stream.concat(global, single).toList();
  }
}
