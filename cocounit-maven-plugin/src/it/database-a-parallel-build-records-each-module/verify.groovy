evaluate(new File(itDirectory, 'steps.groovy'))

def project = sample('childrenpom')
['child1': 'C', 'child2': 'A'].each { child, name ->
    def tests = new File(project, "$child/src/test/java/p")
    4.times { i ->
        new File(tests, "Many${name}${i}Test.java").setText("package p;\n\npublic class Many${name}${i}Test {\n\n" +
                "    @org.junit.Test\n    public void test() {\n    }\n}\n", 'UTF-8')
    }
}
// Both children share options, as the selection reads JVM-global statics.
def arguments = ['-T', '2', '-DforkCount=3', '-DreuseForks=false', '-Dcocounit.xargs=hash.algorithm=MD5',
        'clean', 'test']
def output = step(project, 0, 15, *arguments)
['WARNING: Cocounit', 'Locked by another process', 'Lock file recently modified'].each { text ->
    assert !output.contains(text): output
}
['child1': 'C', 'child2': 'A'].each { child, name ->
    def recorded = query(new File(project, "$child/cocounit.mv.db"), 'SELECT className FROM Test')
    assert recorded.sort() == (['p.' + name + 'Test'] + (0..3).collect { "p.Many${name}${it}Test".toString() }).sort(): recorded
    assert sizeOverCompacted(new File(project, "$child/cocounit.mv.db")) <= 1.5
}
step(project, 0, 0, *arguments)
true
