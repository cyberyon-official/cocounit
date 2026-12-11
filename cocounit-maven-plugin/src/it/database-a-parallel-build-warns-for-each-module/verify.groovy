evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('childrenpom')
def databases = ['child1', 'child2'].collect { new File(project, "$it/cocounit.mv.db") }
databases.each { assert it.mkdir() }
// One run passes by luck under a crossing: ten make a loss near certain.
10.times {
    def output = step(project, 0, 2, '-T', '2', 'test')
    def warned = output.readLines().findAll { it.contains('WARNING: Cocounit cannot use ') }.collect {
        def start = it.indexOf('cannot use ') + 'cannot use '.length()
        new File(it.substring(start, it.indexOf(' (', start))).canonicalFile
    }
    assert warned.sort() == databases*.canonicalFile.sort(): output
    databases.each { assert it.isDirectory() }
}
true
