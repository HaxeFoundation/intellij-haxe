class Box<T> {
  public function new() {}
}
class FirstIntBox extends Box<Int> {}
class SecondIntBox extends Box<Int> {}

class UnifySubclassesOfGeneric {
  static function ints(flag:Bool):Box<Int> {
    return flag ? new FirstIntBox() : new SecondIntBox();
  }
  static function strings(flag:Bool):Box<String> {
    return <error descr="Incompatible type: Box<Int> should be Box<String>">flag ? new FirstIntBox() : new SecondIntBox()</error>;
  }
}
