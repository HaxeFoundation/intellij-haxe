class CollectionsFilledLater {
  static function test(points:Array<{x:Float}>):Void {
    var rows = [];
    rows.push({kind: "a", count: 1});
    rows.sort((a, b) -> b.count - a.count);
    trace(rows[0].<warning descr="Unresolved symbol">nope</warning>);

    var names = [];
    names.pop();
    names.push("a");
    for (name in names) trace(name.length, name.<warning descr="Unresolved symbol">nope</warning>);

    var stack = [];
    for (point in points) {
      while (stack[0].x > point.x) stack.pop();
      stack.push(point);
    }
    for (point in stack) trace(point.x, point.<warning descr="Unresolved symbol">nope</warning>);

    var words = new Map();
    words.keys();
    words.set("a", "b");
    trace(words.get("a").length, words.get("a").<warning descr="Unresolved symbol">nope</warning>);
  }
}
