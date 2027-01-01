import haxe.macro.Expr;

class Pick {
  public static macro function first(a:Expr, b:Expr):Expr {
    return a;
  }
}

class OperatorOnMacroCall {
  static function test(flag:Bool):Bool {
    return flag && Pick.first(true, false);
  }
}
