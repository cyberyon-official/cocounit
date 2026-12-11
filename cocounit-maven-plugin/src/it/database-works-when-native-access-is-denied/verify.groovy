evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
step(project, 0, 0, 'cocounit:clean', 'clean')

def first = step(project, 0, 5, '-DargLine=--illegal-native-access=deny', 'clean', 'test')
def second = step(project, 0, 0, '-DargLine=--illegal-native-access=deny', 'clean', 'test')
for (output in [first, second]) {
    assert !output.contains('WARNING: Cocounit'): output
    assert !output.contains('restricted method'): output
}
true
