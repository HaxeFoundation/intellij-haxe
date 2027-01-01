class IndexAccessOperator {
  static function test(flag:Bool, rows:haxe.ds.Vector<Array<Int>>):Void {
    trace(rows[0].length);
    trace(rows[0].<warning descr="Unresolved symbol">nope</warning>);
    for (row in flag ? [rows[0]] : [rows[1], rows[2]]) trace(row.length, row.<warning descr="Unresolved symbol">nope</warning>);
  }
}
