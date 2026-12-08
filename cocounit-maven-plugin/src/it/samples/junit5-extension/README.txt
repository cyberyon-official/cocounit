Test that Cocounit records the dependencies of a JUnit 5 (Jupiter) test
class that are used only while Jupiter prepares the class, i.e., before
the class starts: the Limit extension (declared with @ExtendWith on
LimitedTest) reads Settings only in its constructor.  After Settings
changes, LimitedTest is selected (and OtherTest is not).

The file in META-INF/services registers Limit and OtherTestCaller for
the runs that enable the auto-detection of extensions.  In such runs,
OtherTestCaller uses OtherTest before the first class starts, so that
class is also selected after OtherTest changes.

CallingTest extends OtherTest and calls LimitedTest, so it is selected
after either of them changes.

SettingsLocks, the @ResourceLock provider of LockedTest (JUnit 5.12+),
inspects Settings by name while JUnit inspects the test classes.  After
Settings changes, LockedTest is selected.  So are JUnitPackageLockedTest,
whose provider is in a package org.junit.*, and JUnitHelperLockedTest,
whose provider inspects Settings through a JUnit helper.
