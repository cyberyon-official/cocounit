evaluate(new File(itDirectory, 'steps.groovy'))

checkFieldAdded('LimitedTest,OtherTest', 'OtherTest', 2, '-Djunit.jupiter.extensions.autodetection.enabled=true')
true
