class RestArgumentMembers {
  static function test(...numbers:Int):Void {
    trace(numbers.length, numbers[0], numbers.toArray(), numbers.append(1));
    for (number in numbers) trace(number);
    trace(numbers.<warning descr="Unresolved symbol">join</warning>(","));
  }
}
