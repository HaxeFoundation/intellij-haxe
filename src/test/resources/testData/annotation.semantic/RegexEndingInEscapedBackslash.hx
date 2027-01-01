class RegexEndingInEscapedBackslash {
    static function main() {
        var a:String = ~/\\/g.replace("C:\\a\\b", "/");
        var b:String = ~/[\\\/]/g.replace("D:\\c\\d", "/");
        var wrong:Int = <error descr="Incompatible type: EReg should be Int">~/\\/g</error>;
    }
}
