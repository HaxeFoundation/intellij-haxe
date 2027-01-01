import haxe.ds.*;

class WildcardImportedClassAsValue {
  static function test(o:Dynamic):Void {
    var isMap = Std.downcast(o, StringMap) != null;
    var type:Class<Dynamic> = IntMap;
    Type.createInstance(IntMap, []);
    var map:StringMap<Int> = new StringMap<Int>();
    ArraySort.sort([1], (a, b) -> a - b);
  }
}
