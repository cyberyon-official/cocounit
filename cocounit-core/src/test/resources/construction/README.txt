Tests that constructors of every shape (a throw on the first call,
this(...), objects built in the super(...) arguments, a try/catch, an
inner and an anonymous class) load and run under the agent, and that
a constructor that throws does not link its class to what the test
class uses after the throw: ATest uses D after Thrower threw, BTest
only constructs Thrower, so a change to D reruns ATest alone.  D1 and
D2 are two versions of D.

It also tests that a constructor storing its argument in a static of
its own class links that class to the caller: WriterTest builds
new Reg(V.v()), ReaderTest only reads Reg.last, so a change to V
reruns both.  V1 and V2 are two versions of V.
