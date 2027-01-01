class NestedAssignmentOfNew {
  static function test():Void {
    var all = new Map<String, Map<String, Int>>();
    var one = all.get("a");
    if (one == null) all.set("a", one = new Map());
    one.set("b", 1);
    trace(one.<warning descr="Unresolved symbol">nope</warning>);
  }
}
