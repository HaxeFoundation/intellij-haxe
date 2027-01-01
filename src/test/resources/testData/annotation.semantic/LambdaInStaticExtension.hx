using LambdaInStaticExtension.Rows;

class Rows {
  public static function pick<T>(rows:Array<T>, test:T->Bool):T return rows[0];
}

class LambdaInStaticExtension {
  static function test(rows:Array<{name:String}>):Void {
    rows.pick(row -> row.name == "a");
    rows.pick(row -> row.<warning descr="Unresolved symbol">nope</warning>);
  }
}
