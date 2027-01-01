class Test {
  var structures = [for (i in 0...3) {values: ['a' => i]}];
  var filtered = [for (i in 0...3) if (i > 1) {values: ['a' => i]}];
  var maps = [for (i in 0...3) ['a' => i]];
  var mapOfMaps = [for (i in 0...3) i => ['a' => i]];
}
