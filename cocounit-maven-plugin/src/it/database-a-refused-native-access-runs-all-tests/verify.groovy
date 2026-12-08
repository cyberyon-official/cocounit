evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
step(project, 0, 0, 'cocounit:clean', 'clean')

def first = step(project, 0, 5, '-DargLine=--illegal-native-access=deny', 'clean', 'test')
assert first.contains('WARNING: Cocounit'): first
def second = step(project, 0, 5, '-DargLine=--illegal-native-access=deny', 'clean', 'test')
assert second.contains('WARNING: Cocounit'): second
