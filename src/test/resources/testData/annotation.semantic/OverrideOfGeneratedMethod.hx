class Builder {
  public static macro function build() { return null; }
}

@:build(Builder.build())
class Base {
  public function new() {}
}
class Child extends Base {
  override public function hello():String { return "child"; }
}
class GrandChild extends Child {
  override public function other():String { return "grandchild"; }
}

@:autoBuild(Builder.build())
interface Built {}
class BuiltBase implements Built {
  public function new() {}
}
class BuiltChild extends BuiltBase {
  override public function hello():String { return "child"; }
}

class PlainBase {
  public function new() {}
}
class PlainChild extends PlainBase {
  <error descr="Overriding nothing">override</error> public function hello():String { return "child"; }
}
