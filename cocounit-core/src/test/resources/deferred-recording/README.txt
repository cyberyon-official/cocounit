Test that deferred recording records the same as by default when Maven
does not run the tests: SecondTest runs until the record of FirstTest is
saved, TwiceTest uses another class at each run, RecordedTest is changed
between two runs, and ExitTest ends the JVM once other classes ended.
