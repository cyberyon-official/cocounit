BTest runs first and computes static values from D.v(). Built with
-DmainSources=src/changed/java, where D.v() returns 0, every test class
that uses one of these values has to be selected, and fails.
UnrelatedTest uses none of them: it stays skipped.

-DtestSources selects the JUnit version of the tests.

src/test/counter: EarlierTest and LaterTest both increase a static
counter. src/test/counter-changed edits EarlierTest only: LaterTest
stays skipped.

src/test/stored: BTest stores D.v() into a static Map (computed inside
computeIfAbsent, before anything else touches D), a static array, a
static List, a static AtomicInteger and static fields set through
Field. One owner class and one reader per way. UnrelatedTest uses
only a static array BTest reads and a class whose instance field BTest
sets through Field.
