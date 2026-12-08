Tests that the test classes of a JUnit Platform suite (@Suite of the
junit-platform-suite engine) are selected individually: after a change
to C (C1 and C2 are two versions of C), only ATest, which uses C, is
run (scenario of upstream Ekstazi PR #41).
