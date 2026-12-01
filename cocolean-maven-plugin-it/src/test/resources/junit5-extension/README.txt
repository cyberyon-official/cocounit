Test that Cocolean records the dependencies of a JUnit 5 (Jupiter) test
class that are used only while Jupiter prepares the class, i.e., before
the class starts: the Limit extension (declared with @ExtendWith on
LimitedTest) reads Settings only in its constructor.  After Settings
changes, LimitedTest is selected (and OtherTest is not).
