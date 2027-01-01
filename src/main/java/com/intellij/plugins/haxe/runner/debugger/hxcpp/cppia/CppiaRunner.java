package com.intellij.plugins.haxe.runner.debugger.hxcpp.cppia;

import com.intellij.plugins.haxe.runner.HaxePlainRunner;

public class CppiaRunner extends HaxePlainRunner {

  public CppiaRunner() {
    super("HaxeCppiaRunner", CppiaRunConfiguration.class);
  }
}
