evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('junit5-jupiter')
step(project, 0, 5, '-Dcocounit.xargs=hash.algorithm=MD5', 'clean', 'test')
def output = step(project, 0, null, '-Dcocounit.xargs=hash.algorithm=MD5', 'cocounit:predict')
assert output.readLines().count { it ==~ /.*NonAffected::.*/ } == 2: output
true
