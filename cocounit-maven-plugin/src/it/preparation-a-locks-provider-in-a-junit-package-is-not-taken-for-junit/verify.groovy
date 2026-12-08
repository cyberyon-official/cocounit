evaluate(new File(itDirectory, 'steps.groovy'))

checkRerun('JUnitPackageLockedTest', 1, 'src/main/java/p/Settings.java', 'return 5;', 'return 6;', 1)
true
