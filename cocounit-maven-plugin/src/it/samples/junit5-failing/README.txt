Test that Cocounit records failing JUnit 5 test classes: with
-Dcocounit.forcefailing=true, the failing class (FailTest) is run again
even if it is not affected, while the passing class (OkTest) is not.
