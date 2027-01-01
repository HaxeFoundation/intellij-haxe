class Initialised {
  static function __init__() {}
  static function <warning descr="Method 'init' is never used">init</warning>() {}
}

class ExampleTest implements utest.ITest {
  function setupClass() {}
  function setup() {}
  function teardown() {}
  function testAddition() {}
  function specRounding() {}
  function <warning descr="Method 'helper' is never used">helper</warning>() {}
}

class NoTest {
  function <warning descr="Method 'setup' is never used">setup</warning>() {}
  function <warning descr="Method 'testAddition' is never used">testAddition</warning>() {}
}
