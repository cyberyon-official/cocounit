evaluate(new File(itDirectory, 'steps.groovy'))

checkFieldAdded('CallingTest,OtherTest', 'OtherTest', 2)
checkFieldAdded('CallingTest,LimitedTest', 'LimitedTest', 2)
true
