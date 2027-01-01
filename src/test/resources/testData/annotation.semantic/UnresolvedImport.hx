import <error descr="Unresolved symbol">missing</error>.<error descr="Unresolved symbol">SampleAssert</error>;

class UnresolvedImport {
  static function test():Void {
    <error descr="Unresolved type">SampleAssert</error>.<warning descr="Unresolved symbol">equals</warning>(1, 2);
  }
}
