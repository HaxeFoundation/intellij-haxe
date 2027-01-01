class ParenthesizedNullable {
  static function test(s:Null<String>, ?t:String):Void {
    trace((s == null ? "" : s).toLowerCase());
    trace((t != null ? t : "a").toLowerCase());
    trace((s == null ? "" : s).<warning descr="Unresolved symbol">nope</warning>);
  }
}
