evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def options = ['-Dcocounit.methodselection=true', '-Dcocounit.forcefailing=true',
        '-Dcocounit.xargs=dependencies.format=PREFIX_TXT', ARG_LINE, 'clean', 'test']

def first = step(project, 0, 5, *options)
def second = step(project, 0, 0, *options)

assert !first.contains('WARNING: Cocounit'): first
assert !second.contains('WARNING: Cocounit'): second
assertNoWarning(first)
