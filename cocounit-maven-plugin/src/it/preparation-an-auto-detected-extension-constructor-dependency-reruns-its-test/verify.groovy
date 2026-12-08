evaluate(new File(itDirectory, 'steps.groovy'))

checkRerun('LimitedTest', 1, 'src/main/java/p/Settings.java', 'return 5;', 'return 6;', 1,
        '-Djunit.jupiter.extensions.autodetection.enabled=true')
true
