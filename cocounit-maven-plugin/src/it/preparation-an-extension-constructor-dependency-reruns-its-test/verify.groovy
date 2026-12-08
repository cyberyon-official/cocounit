evaluate(new File(itDirectory, 'steps.groovy'))

checkRerun('LimitedTest,OtherTest', 2, 'src/main/java/p/Settings.java', 'return 5;', 'return 6;', 1)
true
