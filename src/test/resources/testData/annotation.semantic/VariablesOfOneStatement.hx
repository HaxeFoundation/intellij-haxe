class VariablesOfOneStatement {
  static function test(width:Float):Void {
    var a = 1.0, b = a, c = a + b;
    trace(c);
    for (i in 0...3) {
      var inset = 4.0, right = width - inset - 6;
      trace(right);
    }
    var early = <warning descr="Unresolved symbol">late</warning>, late = 1;
  }
}
