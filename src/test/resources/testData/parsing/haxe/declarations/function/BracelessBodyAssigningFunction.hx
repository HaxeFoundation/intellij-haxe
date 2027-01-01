class Test {
  static var callback:Int->Void;
  static var count:Int = 0;

  static function arrowWithStatement():Void
    callback = _ -> if (count == 0) count++;

  static function arrowWithBlock():Void
    callback = _ -> { if (count == 0) count++; }

  static function functionWithStatement():Void
    callback = function(_) if (count == 0) count++;

  static function last():Void {}
}
