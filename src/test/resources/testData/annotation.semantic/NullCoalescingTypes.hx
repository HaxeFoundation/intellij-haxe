class NullCoalescingTypes {
  static function test(names:Null<Array<String>>, value:Dynamic):Void {
    for (name in names ?? []) trace(name.length, name.<warning descr="Unresolved symbol">nope</warning>);
    var text = value ?? "a";
    trace(text.length, text.<warning descr="Unresolved symbol">nope</warning>);
  }
}
