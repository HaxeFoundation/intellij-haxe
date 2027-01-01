class DowncastTest {

    function test() {
        var dynamicValue:Dynamic;

        //CORRECT
        // make sure assign works ( had problem with missing typeParam. ~ Array should be Array<T>)
        var newVar:Array<String> = Std.downcast(dynamicValue, Array);
        var box:Box<Int> = new SubBox<Int>();
        var subBox:SubBox<Int> = Std.downcast(box, SubBox);
        subBox = Std.downcast(box, SubBox);

        // WRONG
        var newVar:String = <error descr="Incompatible type: Array<unknown> should be String">Std.downcast(dynamicValue, Array)</error>;
        var newVar:Map<String, String> = <error descr="Incompatible type: Array<unknown> should be Map<String, String>">Std.downcast(dynamicValue, Array)</error>;
    }
}

class Box<T> {
    public function new() {}
}

class SubBox<T> extends Box<T> {}
