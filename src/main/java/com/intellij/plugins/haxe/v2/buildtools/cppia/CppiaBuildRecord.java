package com.intellij.plugins.haxe.v2.buildtools.cppia;

import com.intellij.openapi.util.text.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

record CppiaBuildRecord(long startedAt, @NotNull List<String> command, @NotNull List<String> outputs, @NotNull List<Path> inputs) {

  private static final String DEPENDENCIES_FILE = "dependencies.dump";
  private static final int DEPENDENCIES_DEPTH = 2;

  @NotNull
  static CppiaBuildRecord of(long startedAt,
                             @NotNull List<String> command,
                             @NotNull List<Path> outputs,
                             @NotNull Collection<Path> inputs) throws IOException {
    return new CppiaBuildRecord(startedAt, command, stampsOf(outputs), List.copyOf(inputs));
  }

  @Nullable
  static CppiaBuildRecord read(@NotNull Path file) {
    try {
      List<String> lines = Files.readAllLines(file);
      long startedAt = Long.parseLong(lines.get(0));
      int commandEnd = 3 + Integer.parseInt(lines.get(1));
      int outputsEnd = commandEnd + Integer.parseInt(lines.get(2));
      List<Path> inputs = lines.subList(outputsEnd, lines.size()).stream()
        .map(Path::of)
        .toList();
      return new CppiaBuildRecord(startedAt, List.copyOf(lines.subList(3, commandEnd)), List.copyOf(lines.subList(commandEnd, outputsEnd)), inputs);
    }
    catch (IOException | RuntimeException e) {
      return null;
    }
  }

  void write(@NotNull Path file) throws IOException {
    List<String> lines = new ArrayList<>();
    lines.add(String.valueOf(startedAt));
    lines.add(String.valueOf(command.size()));
    lines.add(String.valueOf(outputs.size()));
    lines.addAll(command);
    lines.addAll(outputs);
    for (Path input : inputs) {
      lines.add(input.toString());
    }
    Files.write(file, lines);
  }

  boolean covers(@NotNull List<String> currentCommand, @NotNull List<Path> currentOutputs) {
    try {
      return command.equals(currentCommand)
             && outputs.equals(stampsOf(currentOutputs))
             && inputs.stream().noneMatch(this::isNewer);
    }
    catch (IOException e) {
      return false;
    }
  }

  private boolean isNewer(@NotNull Path input) {
    try {
      return Files.getLastModifiedTime(input).toMillis() > startedAt;
    }
    catch (IOException e) {
      return true;
    }
  }

  @NotNull
  private static List<String> stampsOf(@NotNull List<Path> files) throws IOException {
    List<String> stamps = new ArrayList<>();
    for (Path file : files) {
      stamps.add(Files.size(file) + " " + Files.getLastModifiedTime(file).toMillis() + " " + file);
    }
    return stamps;
  }

  @NotNull
  static Set<Path> compiledSources(@NotNull Path dumpDirectory, @Nullable Path generatedDirectory) throws IOException {
    Set<String> names = new LinkedHashSet<>();
    for (Path dependencies : dependencyFiles(dumpDirectory)) {
      for (String line : Files.readAllLines(dependencies)) {
        names.add(line.startsWith("\t") ? line.substring(1) : StringUtil.trimEnd(line, ":"));
      }
    }
    Set<Path> sources = new LinkedHashSet<>();
    for (String name : names) {
      Path source = pathOrNull(name);
      if (source == null || generatedDirectory != null && source.startsWith(generatedDirectory)) continue;
      if (Files.isRegularFile(source)) sources.add(source);
    }
    return sources;
  }

  @NotNull
  private static List<Path> dependencyFiles(@NotNull Path dumpDirectory) throws IOException {
    try (Stream<Path> files = Files.find(dumpDirectory, DEPENDENCIES_DEPTH, (file, attributes) -> file.endsWith(DEPENDENCIES_FILE))) {
      return files.toList();
    }
  }

  @Nullable
  private static Path pathOrNull(@NotNull String name) {
    try {
      return name.isBlank() ? null : Path.of(name).normalize();
    }
    catch (InvalidPathException e) {
      return null;
    }
  }
}
