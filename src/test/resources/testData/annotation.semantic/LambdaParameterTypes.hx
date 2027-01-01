typedef Handler = String->Void;

class LambdaParameterTypes {
  static var handler:Handler;
  static var indexed:{name:String}->Int->Void;

  static function returned():Array<String>->Void return names -> trace(names.length, names.<warning descr="Unresolved symbol">nope</warning>);

  static function assigned():Void {
    handler = name -> trace(name.length, name.<warning descr="Unresolved symbol">nope</warning>);
    var local:Handler = name -> trace(name.length, name.<warning descr="Unresolved symbol">nope</warning>);
    indexed = (row, i) -> trace(row.name, row.<warning descr="Unresolved symbol">nope</warning>);
  }
}
