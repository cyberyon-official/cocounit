evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
def output = step(project, 1, null, '-Dcocounit.tracking=json,txt', '-DargLine=-Djava.security.manager=disallow',
        'test')
assert output.contains('add -Djava.security.manager=allow'): output
assert output.contains('From Java 24, remove tracking'): output
true
