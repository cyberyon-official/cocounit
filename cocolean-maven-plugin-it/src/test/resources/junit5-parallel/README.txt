Test that Cocolean never skips an affected JUnit 5 test class when test
classes run concurrently (Jupiter parallel execution enabled in
junit-platform.properties; ATest and BTest wait for each other, so
they overlap): Cocolean then attributes to each class all dependencies
collected in the JVM, so a change to A selects at least ATest.
