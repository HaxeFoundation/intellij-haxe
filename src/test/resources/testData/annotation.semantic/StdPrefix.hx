class StdPrefix {
  static function test(names:std.Array<std.String>):Void {
    trace(names.length);
    trace(std.Std.string(1));
    trace(<warning descr="Unresolved symbol">std</warning>);
  }
}
