class EvalMembers extends EvalMembersBase {
	public static var shared = 5;

	var count = 3;
	var doubled(get, set):Int;
	var child:EvalMembers;

	public function new(?child:EvalMembers) {
		super();
		this.child = child;
	}

	function get_doubled():Int {
		return count * 2;
	}

	function set_doubled(value:Int):Int {
		count = Std.int(value / 2);
		return value;
	}
}

class EvalMembersBase {
	static var inherited = "base";

	var label = "first";

	public function new() {}
}
