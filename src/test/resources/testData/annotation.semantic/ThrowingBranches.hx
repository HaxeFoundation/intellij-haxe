class ThrowingBranches {
  static function test(flag:Bool, limit:Int, map:Map<Int, Int>):Void {
    var a = flag ? map.get(1) : throw "x";
    var b = flag ? throw "x" : map.get(1);
    var c = if (flag) map.get(1) else throw "x";
    var d = if (flag) { trace(1); return; } else limit;
    var e = try map.get(1) catch (error:Dynamic) throw error;
    var f = map.get(1) ?? throw "x";
    trace(a < limit, b < limit, c < limit, d < limit, e < limit, f < limit);

    var returning = function() try { return "a"; } catch (error:Dynamic) { return "b"; };
    trace(returning().length, returning().<warning descr="Unresolved symbol">nope</warning>);
    var rethrowing = () -> try { return "a"; } catch (error:Dynamic) throw error;
    trace(rethrowing().length, rethrowing().<warning descr="Unresolved symbol">nope</warning>);
  }
}
