Tests that use Mockito's inline mock maker (the default since
Mockito 5), which retransforms the mocked classes at runtime, as the
Cocounit agent does when it collects dependencies (upstream Ekstazi
issue #61, "mockito is not working"): mocks of final classes, static
mocks and spies have to work, and the affected tests have to be
selected after a change.

PartialMockTest and PartialMockTwoTest only call a real method of a
mock that Mockito creates without running a constructor (Objenesis):
both have to be selected after a change to Calculator.
