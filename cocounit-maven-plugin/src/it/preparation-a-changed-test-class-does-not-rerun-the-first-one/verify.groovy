evaluate(new File(itDirectory, 'steps.groovy'))

checkFieldAdded('LimitedTest,OtherTest', 'OtherTest', 1)
checkFieldAdded('LimitedTest,OtherTest', 'OtherTest', 1, '-Dcocounit.methodselection=true')
true
