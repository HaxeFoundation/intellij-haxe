package com.intellij.plugins.haxe.v2.buildtools.context;

import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.SimpleModificationTracker;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.plugins.haxe.v2.buildsystem.HaxeBuildFile;
import com.intellij.plugins.haxe.v2.buildtools.HaxeBuildInputs;
import com.intellij.plugins.haxe.v2.buildtools.HaxeContainers;
import com.intellij.plugins.haxe.v2.buildtools.HaxeKnownBuildFiles;
import com.intellij.plugins.haxe.v2.buildtools.info.HaxeDefineContextService;
import com.intellij.plugins.haxe.v2.buildtools.info.HaxeEffectiveBuildFileInfo;
import com.intellij.plugins.haxe.v2.buildtools.settings.HaxeEnvironmentStore;
import com.intellij.plugins.haxe.v2.display.HaxeCompilerCaches;
import com.intellij.psi.PsiElement;
import com.intellij.psi.util.CachedValueProvider;
import com.intellij.psi.util.CachedValuesManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

@Service(Service.Level.PROJECT)
public final class HaxePackageRemaps extends SimpleModificationTracker {

  private record State(@NotNull Map<String, Map<String, String>> byBuildFile, @NotNull List<String> contextInputs) {
  }

  private final Project project;
  private final AtomicReference<State> resolvedUnder = new AtomicReference<>();

  public HaxePackageRemaps(@NotNull Project project) {
    this.project = project;
  }

  @NotNull
  public static HaxePackageRemaps getInstance(@NotNull Project project) {
    return project.getService(HaxePackageRemaps.class);
  }

  @NotNull
  public static String remap(@NotNull String qualifiedName, @NotNull PsiElement element) {
    int firstDot = qualifiedName.indexOf('.');
    String firstSegment = firstDot < 0 ? qualifiedName : qualifiedName.substring(0, firstDot);
    String target = getInstance(element.getProject()).targetOf(firstSegment, element);
    return target == null ? qualifiedName : target + qualifiedName.substring(firstSegment.length());
  }

  @Nullable
  private String targetOf(@NotNull String packageName, @NotNull PsiElement element) {
    Map<String, Map<String, String>> byBuildFile = byBuildFile();
    if (resolvedUnder.get() == null) resolvedUnder.compareAndSet(null, currentState());
    boolean remapped = byBuildFile.values().stream().anyMatch(remaps -> remaps.containsKey(packageName));
    if (!remapped) return null;
    VirtualFile file = HaxeDefineContextService.physicalFileOf(element.getContainingFile());
    HaxeResolveContext context = file == null ? null : HaxeResolveContexts.getInstance(project).contextFor(file);
    return context == null ? null : byBuildFile.getOrDefault(context.path(), Map.of()).get(packageName);
  }

  public void refresh() {
    State after = ReadAction.nonBlocking(this::currentState)
      .expireWith(HaxeDefineContextService.getInstance(project))
      .executeSynchronously();
    State before = resolvedUnder.getAndSet(after);
    if (before == null || before.equals(after)) return;
    incModificationCount();
    HaxeCompilerCaches.dropPsiCachesAndRestartLater(project, "haxe: package remaps changed");
  }

  @NotNull
  private State currentState() {
    Map<String, Map<String, String>> byBuildFile = byBuildFile();
    if (byBuildFile.isEmpty()) return new State(byBuildFile, List.of());
    List<String> contextInputs = new ArrayList<>();
    for (HaxeBuildFile buildFile : HaxeKnownBuildFiles.all(project)) {
      contextInputs.add(buildFile.file().getPath());
    }
    contextInputs.add("active " + HaxeKnownBuildFiles.effectiveActivePath(project));
    for (String containerId : HaxeContainers.containerIds(project)) {
      HaxeEnvironmentStore.CompileCommand command = HaxeEnvironmentStore.getInstance(project).getCompileCommand(containerId);
      if (command != null) contextInputs.add(containerId + " " + command.buildFilePath());
    }
    return new State(byBuildFile, contextInputs);
  }

  @NotNull
  private Map<String, Map<String, String>> byBuildFile() {
    return CachedValuesManager.getManager(project).getCachedValue(project, () ->
      CachedValueProvider.Result.create(computeByBuildFile(), HaxeBuildInputs.getInstance(project).dependencies()));
  }

  @NotNull
  private Map<String, Map<String, String>> computeByBuildFile() {
    Map<String, Map<String, String>> byBuildFile = new LinkedHashMap<>();
    for (HaxeBuildFile buildFile : HaxeKnownBuildFiles.all(project)) {
      Map<String, String> remaps = HaxeEffectiveBuildFileInfo.of(project, buildFile).packageRemaps();
      if (!remaps.isEmpty()) byBuildFile.put(buildFile.file().getPath(), remaps);
    }
    return byBuildFile;
  }
}
