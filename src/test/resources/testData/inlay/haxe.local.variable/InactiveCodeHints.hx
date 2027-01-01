package testData.inlay.haxe.local.variable;
class InactiveCodeHints {
    public function new() {
        #if some_define_nobody_sets
        var inactive = "";
        #else
        var active/*<# :|String #>*/ = "";
        #end
    }
}
