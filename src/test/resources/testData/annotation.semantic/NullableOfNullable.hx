class Dict<V> {
  public function new() {}
  public function get(key:String):Null<V> return null;
}

class NullableOfNullable {
  static function test(names:Dict<Null<String>>, hooks:Map<Int, Null<{?release:Void->Void}>>):Void {
    var name = names.get("a");
    if (name != null && name.length > 0) trace(name.<warning descr="Unresolved symbol">nope</warning>);

    var hook = hooks.get(1);
    if (hook != null && hook.release != null) hook.release();
    trace(hook.<warning descr="Unresolved symbol">nope</warning>);
  }
}
