Tests that use Mockito's inline mock maker (the default since
Mockito 5), which retransforms the mocked classes at runtime, as the
Cocounit agent does when it collects dependencies (upstream Ekstazi
issue #61, "mockito is not working"): mocks of final classes, static
mocks and spies have to work, and the affected tests have to be
selected after a change.

PartialMockTest and PartialMockTwoTest only call real methods of a
mock that Mockito creates without running a constructor (Objenesis),
one of them inherited from Base: both have to be selected after a
change to Calculator or to Base.

RetransformTest retransforms Ticker twice, as agents may do; Ticker
must keep its probes, so TickerUserTest, which runs next in the same
JVM, has to be selected after a change to Ticker.
