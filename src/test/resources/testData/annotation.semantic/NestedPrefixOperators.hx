class NestedPrefixOperators {
    static function isSet(value:Null<Int>):Bool {
        return !!(value != null && value == 1);
    }

    static function negatedTwice(value:Int):Int {
        return - -value;
    }

    static function main() {
        var set:Bool = !!isSet(1);
        var number:Int = ~~negatedTwice(2);
        var wrong:String = <error descr="Incompatible type: Bool should be String">!!set</error>;
    }
}
